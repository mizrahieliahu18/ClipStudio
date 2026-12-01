package com.clipstudio.local;

import static org.junit.Assert.assertEquals;
import com.clipstudio.local.DriveSync.Action;
import org.junit.Test;

public class DriveSyncChecks {
    @Test public void newFilesTravel() {
        assertEquals(Action.UPLOAD, DriveSync.decide(100, null, -1, null, 0, false));
        assertEquals(Action.DOWNLOAD, DriveSync.decide(-1, "t1", -1, null, 0, false));
    }
    @Test public void editsTravel() {
        assertEquals(Action.NONE, DriveSync.decide(100, "t1", 100, "t1", 100, false));
        assertEquals(Action.UPLOAD, DriveSync.decide(200, "t1", 100, "t1", 100, false));
        assertEquals(Action.DOWNLOAD, DriveSync.decide(100, "t2", 100, "t1", 300, false));
    }
    @Test public void deletionsTravel() {
        assertEquals(Action.DELETE_REMOTE, DriveSync.decide(-1, "t1", 100, "t1", 100, false));
        assertEquals(Action.DELETE_LOCAL, DriveSync.decide(100, null, 100, "t1", 0, false));
        // Edited here after the other device deleted it: keep it.
        assertEquals(Action.UPLOAD, DriveSync.decide(200, null, 100, "t1", 0, false));
        // Deleted here but changed on the other device: bring it back.
        assertEquals(Action.DOWNLOAD, DriveSync.decide(-1, "t2", 100, "t1", 300, false));
    }
    @Test public void conflictsKeepNewestOrMerge() {
        assertEquals(Action.UPLOAD, DriveSync.decide(500, "t2", 100, "t1", 300, false));
        assertEquals(Action.DOWNLOAD, DriveSync.decide(200, "t2", 100, "t1", 300, false));
        assertEquals(Action.MERGE, DriveSync.decide(200, "t2", 100, "t1", 300, true));
    }
}
