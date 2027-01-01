// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// Identity profiles on Android 12+ keep ro.boot.qemu=0 so apps see no
// emulator flag and zygote's Build.IS_EMULATOR stays false. ClipboardService,
// however, creates its emulator clipboard bridge only if that property is 1
// while it initializes in system_server. This helper is started by init when
// system_server reports its start:
//
//   1. It waits for system_server, then sets ro.boot.qemu=1.
//   2. It watches system_server's task names until ClipboardService's handler
//      thread exists (the clipboard bridge is constructed before that thread
//      starts), then sets ro.boot.qemu=0 again.
//   3. It restarts the emulated camera provider: that provider chooses its
//      camera count from ro.boot.qemu when it starts, and may have started by
//      the time of the temporary 1. The restart makes it see the final 0.
//
// The ro.* property store cannot be changed through init after boot, so this
// writes the mapped property value directly, following bionic's seqlock and
// dirty-backup protocol (the same operation Magisk's resetprop does). The
// property area is located through __system_property_find() and
// /proc/self/maps; unexpected layouts fail without writing.
//
// The guest is arm64 (Nestbox's Android 12+ images). The layout used here is
// AOSP's Android 12-14 shared-memory property layout.

#define _GNU_SOURCE

#include <ctype.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <linux/futex.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/system_properties.h>
#include <sys/wait.h>
#include <unistd.h>

#define TARGET_NAME "ro.boot.qemu"
#define TARGET_VALUE "0"
#define CAMERA_PROVIDER_SERVICE "vendor.camera-provider-2-7-google"
#define SYSTEM_SERVER_COMM "system_server"
#define CLIPBOARD_THREAD_PREFIX "Clipboard"

// AOSP bionic (Android 12--14): prop_area has 28 reserved uint32_t words
// before the data, and prop_bt has five uint32_t fields. The dirty backup
// area starts after the root prop_bt node.
#define PROP_AREA_MAGIC 0x504f5250u
#define PROP_AREA_VERSION 0xfc6ed0abu
#define PROP_AREA_HEADER_BYTES 128u
#define PROP_DIRTY_OFFSET (PROP_AREA_HEADER_BYTES + 5u * sizeof(uint32_t))
#define PROP_NAME_OFFSET (sizeof(uint32_t) + PROP_VALUE_MAX)

// The property watcher is launched just after SystemServer sets this.
// SystemServer creates ClipboardService much later in its startup sequence.
#define WAIT_SERVER_MS 10000
#define WAIT_CLIPBOARD_MS 60000
#define POLL_INTERVAL_US 10000

struct raw_prop_info {
    uint32_t serial;
    char value[PROP_VALUE_MAX];
    char name[];
};

static int fail(const char *message) {
    dprintf(STDERR_FILENO, "clipbridge: %s\n", message);
    return 1;
}

static int fail_errno(const char *message) {
    dprintf(STDERR_FILENO, "clipbridge: %s: %s\n", message, strerror(errno));
    return 1;
}

static void wake_waiters(uint32_t *serial) {
    // bionic's property readers wait on the shared futex; waking is harmless
    // when nobody is waiting.
    syscall(SYS_futex, serial, FUTEX_WAKE, INT_MAX, NULL, NULL, 0);
}

static int all_digits(const char *text) {
    if (*text == '\0') return 0;
    for (; *text != '\0'; text++) {
        if (!isdigit((unsigned char)*text)) return 0;
    }
    return 1;
}

static void trim_newline(char *text) {
    size_t length = strlen(text);
    while (length > 0 && (text[length - 1] == '\n' || text[length - 1] == '\r')) {
        text[--length] = '\0';
    }
}

static int read_small_file(const char *path, char *buffer, size_t capacity) {
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return -1;
    const ssize_t length = read(fd, buffer, capacity - 1);
    const int saved_errno = errno;
    close(fd);
    if (length < 0) {
        errno = saved_errno;
        return -1;
    }
    buffer[length] = '\0';
    return (int)length;
}

/// Finds the /dev/__properties__ file that maps `address`, returning its
/// basename and the byte offset of `address` in that file.
static int backing_area(const void *address, char *name, size_t name_size,
                        unsigned long *file_offset) {
    FILE *maps = fopen("/proc/self/maps", "r");
    if (maps == NULL) return -1;

    const unsigned long wanted = (unsigned long)(uintptr_t)address;
    char line[PATH_MAX + 256];
    int result = -1;
    while (fgets(line, sizeof(line), maps) != NULL) {
        unsigned long start, end, offset, inode;
        char perms[8], dev[32], path[PATH_MAX];
        const int fields = sscanf(line, "%lx-%lx %7s %lx %31s %lu %4095[^\n]",
                                  &start, &end, perms, &offset, dev, &inode, path);
        if (fields < 2 || wanted < start || wanted >= end) continue;
        if (fields < 7) {
            errno = ENOENT;
            break;
        }
        char *path_start = path;
        while (*path_start == ' ') path_start++;
        if (*path_start != '/') {
            errno = ENOENT;
            break;
        }
        char *deleted = strstr(path_start, " (deleted)");
        if (deleted != NULL) *deleted = '\0';
        const char *base = strrchr(path_start, '/');
        if (base == NULL || base[1] == '\0' || strlen(base + 1) >= name_size) {
            errno = ENOENT;
            break;
        }
        strcpy(name, base + 1);
        *file_offset = offset + (wanted - start);
        result = 0;
        break;
    }
    fclose(maps);
    return result;
}

static int update_global_serial(void) {
    int fd = open("/dev/__properties__/properties_serial", O_RDWR | O_CLOEXEC);
    if (fd < 0) return -1;
    struct stat st;
    if (fstat(fd, &st) != 0 || st.st_size < (off_t)PROP_AREA_HEADER_BYTES) {
        const int saved_errno = errno;
        close(fd);
        errno = saved_errno != 0 ? saved_errno : EINVAL;
        return -1;
    }
    void *area = mmap(NULL, (size_t)st.st_size, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
    close(fd);
    if (area == MAP_FAILED) return -1;
    const uint32_t *words = (const uint32_t *)area;
    if (words[2] != PROP_AREA_MAGIC || words[3] != PROP_AREA_VERSION) {
        munmap(area, (size_t)st.st_size);
        errno = EINVAL;
        return -1;
    }
    uint32_t *serial = (uint32_t *)((char *)area + sizeof(uint32_t));
    const uint32_t value = __atomic_load_n(serial, __ATOMIC_RELAXED);
    __atomic_store_n(serial, value + 1u, __ATOMIC_RELEASE);
    wake_waiters(serial);
    munmap(area, (size_t)st.st_size);
    return 0;
}

/// Sets ro.boot.qemu to `value` through bionic's property-area protocol.
static int set_boot_qemu(const char *value) {
    const size_t length = strlen(value);
    if (length >= PROP_VALUE_MAX) return fail("new value is too long");

    prop_info *info = (prop_info *)__system_property_find(TARGET_NAME);
    if (info == NULL) return fail("boot property not found");

    char area_name[NAME_MAX + 1];
    unsigned long file_offset = 0;
    if (backing_area(info, area_name, sizeof(area_name), &file_offset) != 0) {
        return fail_errno("cannot locate property area");
    }
    char area_path[PATH_MAX];
    if (snprintf(area_path, sizeof(area_path), "/dev/__properties__/%s", area_name) >=
        (int)sizeof(area_path)) {
        return fail("property area path too long");
    }

    int fd = open(area_path, O_RDWR | O_CLOEXEC);
    if (fd < 0) return fail_errno("cannot open property area");
    struct stat st;
    if (fstat(fd, &st) != 0) {
        const int saved_errno = errno;
        close(fd);
        errno = saved_errno;
        return fail_errno("cannot stat property area");
    }
    const size_t area_size = (size_t)st.st_size;
    if (file_offset > (unsigned long)area_size ||
        area_size - file_offset < PROP_NAME_OFFSET + sizeof(TARGET_NAME)) {
        close(fd);
        return fail("property area is too small");
    }
    if (area_size < (size_t)(PROP_DIRTY_OFFSET + PROP_VALUE_MAX)) {
        close(fd);
        return fail("property area has no dirty backup area");
    }
    void *area = mmap(NULL, area_size, PROT_READ | PROT_WRITE, MAP_SHARED, fd, 0);
    close(fd);
    if (area == MAP_FAILED) return fail_errno("cannot map property area");

    int result = 1;
    const uint32_t *words = (const uint32_t *)area;
    if (words[2] != PROP_AREA_MAGIC || words[3] != PROP_AREA_VERSION) {
        dprintf(STDERR_FILENO, "clipbridge: unexpected property area layout\n");
        goto out;
    }
    struct raw_prop_info *raw = (struct raw_prop_info *)((char *)area + file_offset);
    if (strncmp(raw->name, TARGET_NAME, sizeof(TARGET_NAME)) != 0) {
        dprintf(STDERR_FILENO, "clipbridge: property moved in the area\n");
        goto out;
    }

    uint32_t serial = __atomic_load_n(&raw->serial, __ATOMIC_RELAXED);
    const unsigned int old_length = serial >> 24;
    if ((serial & (1u << 16)) != 0 || old_length >= PROP_VALUE_MAX) {
        dprintf(STDERR_FILENO, "clipbridge: unexpected property value layout\n");
        goto out;
    }

    // bionic's prop_info update protocol: make the old value available in the
    // area's dirty backup, mark the serial dirty, write the new value, then
    // publish an even serial with its top byte holding the new length.
    char *dirty = (char *)area + PROP_DIRTY_OFFSET;
    memcpy(dirty, raw->value, old_length + 1);
    __atomic_thread_fence(__ATOMIC_RELEASE);
    serial |= 1u;
    __atomic_store_n(&raw->serial, serial, __ATOMIC_RELAXED);
    memcpy(raw->value, value, length + 1);
    __atomic_thread_fence(__ATOMIC_RELEASE);
    const uint32_t new_serial =
        ((uint32_t)length << 24) | ((serial + 1u) & 0x00ffffffu);
    __atomic_store_n(&raw->serial, new_serial, __ATOMIC_RELAXED);
    wake_waiters(&raw->serial);

    // Keep the global property-area serial moving for readers that use it to
    // invalidate an entire-area snapshot. It is not needed for direct reads.
    if (update_global_serial() != 0) {
        dprintf(STDERR_FILENO, "clipbridge: global serial: %s\n", strerror(errno));
    }

    char current[PROP_VALUE_MAX];
    current[0] = '\0';
    __system_property_read(info, NULL, current);
    if (strcmp(current, value) == 0) {
        result = 0;
    } else {
        dprintf(STDERR_FILENO, "clipbridge: readback did not match\n");
    }

out:
    munmap(area, area_size);
    return result;
}

static void restart_camera_provider(void) {
    const pid_t child = fork();
    if (child == 0) {
        execl("/system/bin/setprop", "setprop", "ctl.restart", CAMERA_PROVIDER_SERVICE,
              (char *)NULL);
        _exit(127);
    }
    if (child > 0) {
        int status;
        while (waitpid(child, &status, 0) < 0 && errno == EINTR) {
        }
    }
}

static pid_t find_system_server(void) {
    DIR *proc = opendir("/proc");
    if (proc == NULL) return -1;
    pid_t found = -1;
    struct dirent *entry;
    while ((entry = readdir(proc)) != NULL) {
        if (!all_digits(entry->d_name)) continue;
        char path[64], comm[64];
        snprintf(path, sizeof(path), "/proc/%s/comm", entry->d_name);
        if (read_small_file(path, comm, sizeof(comm)) <= 0) continue;
        trim_newline(comm);
        if (strcmp(comm, SYSTEM_SERVER_COMM) == 0) {
            found = (pid_t)atoi(entry->d_name);
            break;
        }
    }
    closedir(proc);
    return found;
}

static int clipboard_thread_present(pid_t pid) {
    char task_dir[64];
    snprintf(task_dir, sizeof(task_dir), "/proc/%d/task", (int)pid);
    DIR *tasks = opendir(task_dir);
    if (tasks == NULL) return 0;
    int present = 0;
    struct dirent *entry;
    while ((entry = readdir(tasks)) != NULL) {
        if (!all_digits(entry->d_name)) continue;
        char path[128], comm[64];
        snprintf(path, sizeof(path), "/proc/%d/task/%s/comm", (int)pid, entry->d_name);
        if (read_small_file(path, comm, sizeof(comm)) <= 0) continue;
        trim_newline(comm);
        if (strncmp(comm, CLIPBOARD_THREAD_PREFIX, strlen(CLIPBOARD_THREAD_PREFIX)) == 0) {
            present = 1;
            break;
        }
    }
    closedir(tasks);
    return present;
}

static int monitor_mode(void) {
    pid_t server = -1;
    for (int waited = 0; waited < WAIT_SERVER_MS; waited += POLL_INTERVAL_US / 1000) {
        server = find_system_server();
        if (server > 0) break;
        usleep(POLL_INTERVAL_US);
    }
    if (server <= 0) return fail("system_server not found");
    if (clipboard_thread_present(server)) {
        // Too late: ClipboardService already chose its clipboard implementation
        // with qemu=0. Leave the property alone rather than opening a new
        // emulator window after apps may already be running.
        dprintf(STDERR_FILENO, "clipbridge: ClipboardService already initialized\n");
        return 0;
    }
    if (set_boot_qemu("1") != 0) return fail("cannot enable clipboard bridge property");

    int clipboard_ready = 0;
    for (int waited = 0; waited < WAIT_CLIPBOARD_MS; waited += POLL_INTERVAL_US / 1000) {
        if (clipboard_thread_present(server)) {
            clipboard_ready = 1;
            break;
        }
        usleep(POLL_INTERVAL_US);
    }

    const int hidden = set_boot_qemu(TARGET_VALUE);
    restart_camera_provider();
    if (!clipboard_ready) return fail("ClipboardService did not start");
    if (hidden != 0) return fail("cannot hide clipboard bridge property");
    return 0;
}

static int hide_mode(void) {
    if (set_boot_qemu(TARGET_VALUE) != 0) return 1;
    restart_camera_provider();
    return 0;
}

static void usage(void) {
    dprintf(STDERR_FILENO, "usage: clipbridge monitor|hide\n");
}

int main(int argc, char **argv) {
    if (argc == 2 && strcmp(argv[1], "monitor") == 0) return monitor_mode();
    if (argc == 2 && strcmp(argv[1], "hide") == 0) return hide_mode();
    usage();
    return 2;
}
