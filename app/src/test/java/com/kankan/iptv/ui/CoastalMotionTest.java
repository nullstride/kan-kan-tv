package com.kankan.iptv.ui;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class CoastalMotionTest {
    private CoastalMotion scene() {
        float[] water = new float[320 * 240];
        for (int y = 0; y < 240; y++) for (int x = 0; x < 320; x++) {
            boolean rock = x > 180 && x < 220 && y > 110 && y < 160;
            water[y * 320 + x] = x > 96 && !rock ? 1 : 0;
        }
        return new CoastalMotion(320, 240, water);
    }

    @Test public void sixSecondLoopHasNoJumpInPositionOrFoamDensity() {
        CoastalMotion scene = scene();
        scene.update(0);
        float[] positions = scene.vertices.clone();
        int[] colors = scene.colors.clone();
        scene.update(1);
        assertEquals(6000L, CoastalMotion.PERIOD_MS);
        assertArrayEquals(positions, scene.vertices, .001f);
        assertArrayEquals(colors, scene.colors);
    }

    @Test public void rocksAndOuterEdgesStayAnchoredWhileWashMoves() {
        CoastalMotion scene = scene();
        for (int step = 0; step < 12; step++) {
            scene.update(step / 12f);
            for (int row = 0, i = 0; row <= CoastalMotion.ROWS; row++) {
                float y = (float) row / CoastalMotion.ROWS * 240;
                for (int column = 0; column <= CoastalMotion.COLUMNS; column++, i++) {
                    float x = (float) column / CoastalMotion.COLUMNS * 320;
                    boolean rock = x > 183 && x < 216 && y > 114 && y < 156;
                    if (x < 95 || rock || row == 0 || row == CoastalMotion.ROWS
                            || column == CoastalMotion.COLUMNS) {
                        assertEquals(x, scene.vertices[i * 2], .001f);
                        assertEquals(y, scene.vertices[i * 2 + 1], .001f);
                    }
                    assertTrue(Float.isFinite(scene.vertices[i * 2]) && Float.isFinite(scene.vertices[i * 2 + 1]));
                }
            }
        }
    }

    @Test public void incomingFoamChangesShapeAndDensity() {
        CoastalMotion scene = scene();
        scene.update(0);
        float[] positions = scene.vertices.clone();
        int[] colors = scene.colors.clone();
        scene.update(.20f);
        int water = (40 * (CoastalMotion.COLUMNS + 1) + 48);
        assertTrue(Math.abs(positions[water * 2] - scene.vertices[water * 2]) > .2f);
        assertTrue(colors[water] != scene.colors[water]);
        for (int i = 0; i < positions.length; i++) assertTrue(Math.abs(positions[i] - scene.vertices[i]) < 12);
    }

    @Test public void photoMatteSelectsCircledSurfAndExcludesRockAndDistantOcean() {
        assertTrue(CoastalMotion.areaCoverage(.39f, .82f) > .9f);
        assertEquals(0, CoastalMotion.areaCoverage(.75f, .70f), .001f);
        assertTrue(CoastalMotion.waterCoverage(0xff849ebc) > .9f); // Blue-white foam.
        assertEquals(0, CoastalMotion.waterCoverage(0xff603f30), .001f); // Warm rock.
        assertEquals(0, CoastalMotion.waterCoverage(0xff383a3f), .001f); // Cool grey reef.
        assertEquals(0, CoastalMotion.waterCoverage(0xff0a1621), .001f); // Shadowed cliff.
    }
}
