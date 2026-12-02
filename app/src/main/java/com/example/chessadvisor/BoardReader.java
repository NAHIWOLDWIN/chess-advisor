package com.example.chessadvisor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Reads a chess board out of a screenshot. No built-in piece art: the piece shapes are learned
 * from the starting position of whatever chess app is on screen, then matched cell by cell.
 *
 * A snapshot is the board region resampled to SIZE x SIZE ARGB pixels, so every cell is CELL x CELL.
 */
final class BoardReader {
    static final int SIZE = 256;
    static final int CELL = 32;
    private static final int MARGIN = 4;
    private static final int CORE = CELL - 2 * MARGIN;
    private static final int BG_DIFF = 48;
    private static final double EMPTY_FRAC = 0.04;
    private static final double MAX_SCORE = 0.45;

    interface Pixels {
        int argb(int x, int y);
    }

    static final class LearnResult {
        final boolean ok;
        final String message;

        LearnResult(boolean ok, String message) {
            this.ok = ok;
            this.message = message;
        }
    }

    private List<List<int[]>> templates = new ArrayList<>();
    private boolean learned;
    private String lastError = "";

    BoardReader() {
        reset();
    }

    void reset() {
        templates = new ArrayList<>();
        for (int i = 0; i < 13; i++) templates.add(new ArrayList<int[]>());
        learned = false;
    }

    boolean isLearned() {
        return learned;
    }

    String lastError() {
        return lastError;
    }

    /** Resamples the screen rectangle (rx, ry, rw, rh) to a SIZE x SIZE snapshot. */
    static int[] sample(Pixels src, int rx, int ry, int rw, int rh) {
        int[] out = new int[SIZE * SIZE];
        final int sub = 3;
        final int n = sub * sub;
        for (int ty = 0; ty < SIZE; ty++) {
            for (int tx = 0; tx < SIZE; tx++) {
                int r = 0, g = 0, b = 0;
                for (int j = 0; j < sub; j++) {
                    int sy = ry + (int) ((ty + (j + 0.5) / sub) * rh / SIZE);
                    for (int i = 0; i < sub; i++) {
                        int sx = rx + (int) ((tx + (i + 0.5) / sub) * rw / SIZE);
                        int p = src.argb(sx, sy);
                        r += (p >> 16) & 255;
                        g += (p >> 8) & 255;
                        b += p & 255;
                    }
                }
                out[ty * SIZE + tx] = 0xFF000000 | ((r / n) << 16) | ((g / n) << 8) | (b / n);
            }
        }
        return out;
    }

    /** Square index (a1 = 0) for the cell at image row/col, given which colour sits at the bottom. */
    static int squareAt(int row, int col, boolean whiteAtBottom) {
        int file = whiteAtBottom ? col : 7 - col;
        int rank = whiteAtBottom ? 7 - row : row;
        return rank * 8 + file;
    }

    private static int median(int[] v) {
        int[] c = v.clone();
        Arrays.sort(c);
        return c[c.length / 2];
    }

    /** Foreground mask of one cell: 0 where the pixel matches the cell background, else the pixel colour. */
    private static int[] features(int[] snap, int row, int col) {
        int ox = col * CELL, oy = row * CELL;
        int[] cr = new int[64], cg = new int[64], cb = new int[64];
        int k = 0;
        for (int corner = 0; corner < 4; corner++) {
            int cx = ox + ((corner & 1) == 0 ? 0 : CELL - 4);
            int cy = oy + ((corner & 2) == 0 ? 0 : CELL - 4);
            for (int y = 0; y < 4; y++) {
                for (int x = 0; x < 4; x++) {
                    int p = snap[(cy + y) * SIZE + cx + x];
                    cr[k] = (p >> 16) & 255;
                    cg[k] = (p >> 8) & 255;
                    cb[k] = p & 255;
                    k++;
                }
            }
        }
        int br = median(cr), bg = median(cg), bb = median(cb);
        int[] f = new int[CORE * CORE];
        for (int y = 0; y < CORE; y++) {
            for (int x = 0; x < CORE; x++) {
                int p = snap[(oy + MARGIN + y) * SIZE + ox + MARGIN + x];
                int dr = Math.abs(((p >> 16) & 255) - br);
                int dg = Math.abs(((p >> 8) & 255) - bg);
                int db = Math.abs((p & 255) - bb);
                if (Math.max(dr, Math.max(dg, db)) > BG_DIFF) f[y * CORE + x] = p | 0xFF000000;
            }
        }
        return f;
    }

    private static double density(int[] f) {
        int on = 0;
        for (int v : f) if (v != 0) on++;
        return on / (double) f.length;
    }

    /** Normalised mismatch between a cell and a template, 0 = identical, 1 = nothing in common. */
    private static double score(int[] a, int[] b) {
        int mismatch = 0, both = 0;
        double colour = 0;
        for (int i = 0; i < a.length; i++) {
            int x = a[i], y = b[i];
            if (x == 0 && y == 0) continue;
            if (x == 0 || y == 0) {
                mismatch++;
            } else {
                both++;
                int d = Math.abs(((x >> 16) & 255) - ((y >> 16) & 255))
                        + Math.abs(((x >> 8) & 255) - ((y >> 8) & 255))
                        + Math.abs((x & 255) - (y & 255));
                colour += d / 765.0;
            }
        }
        int union = mismatch + both;
        return union == 0 ? 0 : (mismatch + colour) / union;
    }

    /** Piece code 0..12 for a cell, or -1 when nothing learned matches it. */
    private int classify(int[] f) {
        if (density(f) < EMPTY_FRAC) return Position.EMPTY;
        double best = Double.MAX_VALUE;
        int bestCode = -1;
        for (int code = 1; code <= 12; code++) {
            for (int[] t : templates.get(code)) {
                double s = score(f, t);
                if (s < best) {
                    best = s;
                    bestCode = code;
                }
            }
        }
        return best <= MAX_SCORE ? bestCode : -1;
    }

    /**
     * Learns piece shapes from a snapshot that shows the standard starting position,
     * with the given colour at the bottom of the screen.
     */
    LearnResult learn(int[] snap, boolean whiteAtBottom) {
        Position start = Position.start();
        List<List<int[]>> fresh = new ArrayList<>();
        for (int i = 0; i < 13; i++) fresh.add(new ArrayList<int[]>());
        int missing = 0, stray = 0;
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                int code = start.sq[squareAt(row, col, whiteAtBottom)];
                int[] f = features(snap, row, col);
                boolean occupied = density(f) >= EMPTY_FRAC;
                if (code == 0) {
                    if (occupied) stray++;
                } else if (!occupied) {
                    missing++;
                } else {
                    fresh.get(code).add(f);
                }
            }
        }
        if (missing > 0 || stray > 0) {
            return new LearnResult(false, "Start position not seen: " + missing
                    + " empty home squares, " + stray + " occupied middle squares. "
                    + "Reset the board box and check the colour toggle.");
        }
        templates = fresh;
        learned = true;
        int[] back = read(snap, whiteAtBottom);
        if (back == null || !sameAsPosition(back, start)) {
            String why = lastError;
            reset();
            return new LearnResult(false, "Learned shapes did not reproduce the start position (" + why + ").");
        }
        return new LearnResult(true, "Learned 12 piece shapes from 32 squares.");
    }

    static boolean sameAsPosition(int[] board, Position p) {
        for (int i = 0; i < 64; i++) if (board[i] != p.sq[i]) return false;
        return true;
    }

    /** Reads all 64 squares into piece codes, or returns null (see lastError) when the board is unreadable. */
    int[] read(int[] snap, boolean whiteAtBottom) {
        if (!learned) {
            lastError = "piece shapes not learned yet";
            return null;
        }
        int[] board = new int[64];
        int wk = 0, bk = 0;
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                int sq = squareAt(row, col, whiteAtBottom);
                int code = classify(features(snap, row, col));
                if (code < 0) {
                    lastError = "unrecognised piece on " + Position.squareName(sq);
                    return null;
                }
                if (code == Position.WK) wk++;
                if (code == Position.BK) bk++;
                if (Position.type(code) == Position.PAWN && (sq >> 3 == 0 || sq >> 3 == 7)) {
                    lastError = "pawn on back rank at " + Position.squareName(sq);
                    return null;
                }
                board[sq] = code;
            }
        }
        if (wk != 1 || bk != 1) {
            lastError = "king count is " + wk + " white, " + bk + " black";
            return null;
        }
        return board;
    }
}
