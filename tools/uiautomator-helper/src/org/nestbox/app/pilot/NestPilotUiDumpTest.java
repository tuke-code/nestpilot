// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 tuke-code and NestPilot contributors
//
// NestPilot is based on Nestbox by BrainCluster and contributors.
package org.nestbox.app.pilot;

import android.os.Environment;

import com.android.uiautomator.core.UiDevice;
import com.android.uiautomator.testrunner.UiAutomatorTestCase;

import java.io.File;

/**
 * Dumps the active accessibility tree without the system `uiautomator dump`
 * command's wait-for-idle step. Apps with continuous animations never become
 * idle, but UiDevice.dumpWindowHierarchy itself only reads the current root
 * node, so it still captures a useful snapshot.
 */
public final class NestPilotUiDumpTest extends UiAutomatorTestCase {
    public void testDumpUiHierarchy() throws Exception {
        String output = getParams().getString("output");
        if (output == null || output.isEmpty()) {
            output = "nestpilot-ui.xml";
        }
        // UiDevice.dumpWindowHierarchy treats its argument as a file name
        // below /data/local/tmp, not as an absolute path.
        String name = new File(output).getName();
        File file = new File(new File(Environment.getDataDirectory(), "local/tmp"), name);
        if (!file.getParentFile().isDirectory() && !file.getParentFile().mkdirs()) {
            throw new AssertionError("could not create " + file.getParentFile());
        }
        UiDevice device = getUiDevice();
        device.setCompressedLayoutHeirarchy(true);
        // Window transitions (for example a player opening and immediately
        // raising a VIP dialog) can leave the active root momentarily null.
        // Retry briefly without invoking the stock wait-for-idle path.
        boolean dumped = false;
        for (int attempt = 0; attempt < 12 && !dumped; attempt++) {
            if (!file.delete() && file.exists()) {
                throw new AssertionError("could not replace " + file);
            }
            device.dumpWindowHierarchy(name);
            dumped = file.isFile() && file.length() > 0;
            if (!dumped) {
                Thread.sleep(150);
            }
        }
        if (!dumped) {
            throw new AssertionError("no dump at " + file);
        }
        System.out.println("NESTPILOT_UI_DUMP_OK " + file);
    }
}
