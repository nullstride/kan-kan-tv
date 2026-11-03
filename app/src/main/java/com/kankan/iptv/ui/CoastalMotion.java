package com.kankan.iptv.ui;

/** Travelling wash fronts in the near-shore foam of waiting_coast. */
final class CoastalMotion {
    static final long PERIOD_MS = 6000L;
    static final int COLUMNS = 64;
    static final int ROWS = 56;
    final float[] vertices = new float[(COLUMNS + 1) * (ROWS + 1) * 2];
    final int[] colors = new int[(COLUMNS + 1) * (ROWS + 1)];
    private final int width, height;
    private final float[] distances = new float[colors.length];
    private final float[] strength = new float[colors.length];

    CoastalMotion(int width, int height, float[] water) {
        this.width = width;
        this.height = height;
        float[] field = distanceField(width, height, water);
        for (int row = 0, i = 0; row <= ROWS; row++) {
            int y = Math.round((float) row / ROWS * (height - 1));
            for (int column = 0; column <= COLUMNS; column++, i++) {
                int x = Math.round((float) column / COLUMNS * (width - 1));
                float d = field[y * width + x];
                distances[i] = d;
                // The shore and rocks are anchors, not vertices that sway with the wash.
                strength[i] = row == 0 || row == ROWS || column == 0 || column == COLUMNS ? 0
                        : smooth(2, 14, d) * water[y * width + x];
            }
        }
    }

    void update(float progress) {
        double phase = progress * Math.PI * 2;
        float amplitude = height * .008f;
        int i = 0;
        for (int row = 0; row <= ROWS; row++) {
            float y = (float) row / ROWS;
            for (int column = 0; column <= COLUMNS; column++, i++) {
                float x = (float) column / COLUMNS;
                // Constant-phase fronts travel toward decreasing distance from the rocks.
                double front = phase * 2 + .25 * Math.sin(phase) + distances[i] * .055 - y * 2.2;
                float travel = (float) Math.sin(front) * Math.min(amplitude, distances[i] * .32f)
                        * strength[i];
                vertices[i * 2] = x * width - .96f * travel;
                vertices[i * 2 + 1] = y * height + .28f * travel;
                int alpha = Math.round(255 * (.52f + .48f * (.5f + .5f * (float) Math.cos(front))));
                colors[i] = (alpha << 24) | 0x00ffffff;
            }
        }
    }

    static float waterCoverage(int pixel) {
        int r = (pixel >> 16) & 255, g = (pixel >> 8) & 255, b = pixel & 255;
        return smooth(12, 25, g - r) * smooth(20, 36, b - r);
    }

    static float foamCoverage(int pixel) {
        return smooth(55, 135, (pixel >> 16) & 255);
    }

    static float areaCoverage(float x, float y) {
        float dx = (x - .36f) / .18f, dy = (y - .79f) / .32f;
        return 1 - smooth(.78f, 1.05f, (float) Math.hypot(dx, dy));
    }

    private static float[] distanceField(int width, int height, float[] water) {
        float[] field = new float[width * height];
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
            int i = y * width + x;
            field[i] = x == 0 || y == 0 || x == width - 1 || y == height - 1 || water[i] < .5f
                    ? 0 : width + height;
            if (x > 0) field[i] = Math.min(field[i], field[i - 1] + 1);
            if (y > 0) field[i] = Math.min(field[i], field[i - width] + 1);
            if (x > 0 && y > 0) field[i] = Math.min(field[i], field[i - width - 1] + 1.414214f);
        }
        for (int y = height - 1; y >= 0; y--) for (int x = width - 1; x >= 0; x--) {
            int i = y * width + x;
            if (x + 1 < width) field[i] = Math.min(field[i], field[i + 1] + 1);
            if (y + 1 < height) field[i] = Math.min(field[i], field[i + width] + 1);
            if (x + 1 < width && y + 1 < height)
                field[i] = Math.min(field[i], field[i + width + 1] + 1.414214f);
        }
        return field;
    }

    static float smooth(float start, float end, float value) {
        float t = Math.max(0, Math.min(1, (value - start) / (end - start)));
        return t * t * (3 - 2 * t);
    }
}
