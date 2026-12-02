package com.example.chessadvisor;

import java.util.Random;

/** Desktop checks for the pure-Java core. Not part of the Android build. */
public final class SelfTest {
    private static int failures = 0;
    private static int checks = 0;

    private static void check(boolean ok, String msg) {
        checks++;
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + msg);
        }
    }

    private static long perft(Position p, int d) {
        int[] ms = p.legalMoves();
        if (d == 1) return ms.length;
        long n = 0;
        for (int m : ms) n += perft(p.play(m), d - 1);
        return n;
    }

    private static void perftSuite() {
        Object[][] cases = {
                {"rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", new long[]{20, 400, 8902, 197281}},
                {"r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", new long[]{48, 2039, 97862}},
                {"8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", new long[]{14, 191, 2812, 43238}},
                {"r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", new long[]{6, 264, 9467}},
                {"rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", new long[]{44, 1486, 62379}},
        };
        for (Object[] c : cases) {
            Position p = Position.fromFen((String) c[0]);
            long[] want = (long[]) c[1];
            for (int d = 1; d <= want.length; d++) {
                long got = perft(p, d);
                check(got == want[d - 1], "perft " + c[0] + " depth " + d + " got " + got + " want " + want[d - 1]);
            }
        }
    }

    private static void engineSuite() {
        Engine e = new Engine();
        Engine.Result r = e.search(Position.fromFen("6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1"), 500, () -> false);
        check(r.move == (0 | (56 << 6)), "mate in one: got " + Position.moveString(r.move));
        check(r.score >= Engine.MATE - 100, "mate score " + r.score);
        r = e.search(Position.fromFen("4k3/8/8/3q4/8/8/8/3RK3 w - - 0 1"), 500, () -> false);
        check(r.move == (3 | (35 << 6)), "wins queen: got " + Position.moveString(r.move));
        r = e.search(Position.fromFen("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1"), 200, () -> false);
        check(r.noMoves && !r.inCheck, "stalemate detected");
        r = e.search(Position.fromFen("7k/6Q1/6K1/8/8/8/8/8 b - - 0 1"), 200, () -> false);
        check(r.noMoves && r.inCheck, "checkmate detected");
        r = e.search(Position.start(), 400, () -> false);
        boolean legal = false;
        for (int m : Position.start().legalMoves()) if (m == r.move) legal = true;
        check(legal && r.depth >= 3, "start move legal, depth " + r.depth + " nodes " + r.nodes);
        System.out.println("engine start position: " + Position.moveString(r.move)
                + " depth " + r.depth + " nodes " + r.nodes);
    }

    // ---- synthetic screenshot renderer -------------------------------------------------

    private static double d2(double u, double v, double cu, double cv) {
        return (u - cu) * (u - cu) + (v - cv) * (v - cv);
    }

    private static boolean shape(int t, double u, double v) {
        switch (t) {
            case 1:
                return d2(u, v, .5, .64) < .04 || d2(u, v, .5, .38) < .0121;
            case 2:
                return (u >= .3 && u <= .55 && v >= .2 && v <= .8) || (u >= .3 && u <= .75 && v >= .2 && v <= .42);
            case 3:
                return (v >= .25 && v <= .8 && Math.abs(u - .5) <= (v - .25) * .5) || d2(u, v, .5, .2) < .0049;
            case 4:
                return (u >= .28 && u <= .72 && v >= .38 && v <= .8)
                        || (v >= .2 && v < .38 && ((u >= .28 && u <= .4) || (u >= .46 && u <= .54) || (u >= .6 && u <= .72)));
            case 5:
                return (Math.abs(u - .5) + Math.abs(v - .42) <= .3) || (u >= .3 && u <= .7 && v >= .66 && v <= .82);
            default:
                return (u >= .45 && u <= .55 && v >= .12 && v <= .7) || (u >= .32 && u <= .68 && v >= .26 && v <= .36)
                        || (u >= .3 && u <= .7 && v >= .62 && v <= .82);
        }
    }

    private static int rgb(int r, int g, int b) {
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** Renders the board with the pad border; returns pad*2+8*cell square image. */
    private static int[] render(Position pos, boolean whiteBottom, int cell, int pad, int hlFrom, int hlTo, boolean labels) {
        int w = 8 * cell + 2 * pad;
        int[] img = new int[w * w];
        java.util.Arrays.fill(img, rgb(40, 44, 52));
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                int sq = BoardReader.squareAt(row, col, whiteBottom);
                boolean light = (((sq >> 3) + (sq & 7)) & 1) == 1;
                int bg = light ? rgb(240, 217, 181) : rgb(181, 136, 99);
                if (sq == hlFrom || sq == hlTo) bg = light ? rgb(205, 210, 106) : rgb(170, 162, 58);
                int code = pos.sq[sq];
                int t = Position.type(code);
                boolean white = Position.isWhite(code);
                for (int y = 0; y < cell; y++) {
                    for (int x = 0; x < cell; x++) {
                        int c = bg;
                        if (labels && col == 0 && x >= 1 && x <= 4 && y >= 1 && y <= 4) c = rgb(90, 90, 90);
                        if (code != 0) {
                            double u = (x + .5) / cell, v = (y + .5) / cell;
                            if (shape(t, u, v)) {
                                double e = 0.045;
                                boolean edge = !shape(t, u - e, v) || !shape(t, u + e, v)
                                        || !shape(t, u, v - e) || !shape(t, u, v + e);
                                if (white) c = edge ? rgb(20, 20, 20) : rgb(245, 245, 245);
                                else c = edge ? rgb(235, 235, 235) : rgb(50, 50, 50);
                            }
                        }
                        img[(pad + row * cell + y) * w + pad + col * cell + x] = c;
                    }
                }
            }
        }
        return img;
    }

    private static int[] snapshot(Position pos, boolean whiteBottom, int cell, int pad, int from, int to, boolean labels) {
        final int w = 8 * cell + 2 * pad;
        final int[] img = render(pos, whiteBottom, cell, pad, from, to, labels);
        return BoardReader.sample((x, y) -> img[y * w + x], pad, pad, 8 * cell, 8 * cell);
    }

    private static int findMove(Position p, String uci) {
        for (int m : p.legalMoves()) if (Position.moveString(m).equals(uci)) return m;
        throw new IllegalStateException("no legal move " + uci + " in " + p.fen());
    }

    private static boolean boardEq(int[] a, Position p) {
        return BoardReader.sameAsPosition(a, p);
    }

    private static void readerSuite(boolean whiteBottom, int cell, int pad, long seed, boolean labels) {
        String tag = "[" + (whiteBottom ? "W" : "B") + " cell=" + cell + " pad=" + pad + " seed=" + seed + "] ";
        BoardReader br = new BoardReader();
        GameTracker tr = new GameTracker();
        Position p = Position.start();
        BoardReader.LearnResult lr = br.learn(snapshot(p, whiteBottom, cell, pad, -1, -1, labels), whiteBottom);
        check(lr.ok, tag + "learn: " + lr.message);
        if (!lr.ok) return;
        Random rnd = new Random(seed);
        int sync = 0;
        for (int ply = 0; ply < 160; ply++) {
            int[] ms = p.legalMoves();
            if (ms.length == 0) break;
            int m = ms[rnd.nextInt(ms.length)];
            p = p.play(m);
            int[] snap = snapshot(p, whiteBottom, cell, pad, m & 63, (m >> 6) & 63, labels);
            int[] board = br.read(snap, whiteBottom);
            if (board == null || !boardEq(board, p)) {
                check(false, tag + "read mismatch at ply " + ply + ": " + (board == null ? br.lastError() : "wrong piece"));
                return;
            }
            GameTracker.Outcome o = tr.update(board, whiteBottom);
            if (o != GameTracker.Outcome.ADVANCED || tr.position().whiteToMove != p.whiteToMove
                    || !boardEq(board, tr.position())) {
                check(false, tag + "tracker lost sync at ply " + ply + " outcome " + o);
                return;
            }
            sync++;
        }
        check(sync > 40, tag + "only " + sync + " plies tracked");
    }

    private static void scriptedSuite() {
        BoardReader br = new BoardReader();
        Position p = Position.start();
        check(br.learn(snapshot(p, true, 48, 9, -1, -1, true), true).ok, "scripted learn");
        GameTracker tr = new GameTracker();
        String line = "e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 e1g1 f8e7 d2d3 e8g8";
        for (String mv : line.split(" ")) {
            int m = findMove(p, mv);
            p = p.play(m);
            int[] b = br.read(snapshot(p, true, 48, 9, m & 63, (m >> 6) & 63, true), true);
            check(b != null && boardEq(b, p), "scripted read after " + mv);
            if (b != null) check(tr.update(b, true) == GameTracker.Outcome.ADVANCED, "scripted advance " + mv);
        }
        check(p.sq[6] == Position.WK && p.sq[5] == Position.WR && p.sq[62] == Position.BK && p.sq[61] == Position.BR,
                "both castles applied");

        p = Position.start();
        tr.reset();
        for (String mv : "e2e4 a7a6 e4e5 d7d5 e5d6".split(" ")) {
            int m = findMove(p, mv);
            p = p.play(m);
            int[] b = br.read(snapshot(p, true, 48, 9, m & 63, (m >> 6) & 63, true), true);
            check(b != null && boardEq(b, p) && tr.update(b, true) == GameTracker.Outcome.ADVANCED, "ep step " + mv);
        }
        check(p.sq[35] == Position.EMPTY && p.sq[43] == Position.WP, "en passant removed the pawn");

        // promotion: fresh start learn, then jump the tracker to a promotion position
        Position q = Position.fromFen("8/P6k/8/8/8/8/6K1/8 w - - 0 1");
        tr.forceResync(q.sq.length == 64 ? toInts(q) : null, true);
        int m = findMove(q, "a7a8q");
        q = q.play(m);
        int[] b = br.read(snapshot(q, true, 48, 9, m & 63, (m >> 6) & 63, true), true);
        check(b != null && boardEq(b, q), "promotion read");
        if (b != null) {
            check(tr.update(b, true) == GameTracker.Outcome.ADVANCED && tr.position().sq[56] == Position.WQ,
                    "promotion tracked");
        }

        // two-ply gap, then a gap too big -> resync
        p = Position.start();
        tr.reset();
        p = p.play(findMove(p, "d2d4"));
        p = p.play(findMove(p, "d7d5"));
        b = br.read(snapshot(p, true, 48, 9, -1, -1, true), true);
        check(b != null && tr.update(b, true) == GameTracker.Outcome.ADVANCED && tr.lastPlies() == 2, "two-ply gap");
        Random rnd = new Random(5);
        for (int i = 0; i < 8; i++) {
            int[] ms = p.legalMoves();
            p = p.play(ms[rnd.nextInt(ms.length)]);
        }
        b = br.read(snapshot(p, true, 48, 9, -1, -1, true), true);
        check(b != null && tr.update(b, p.whiteToMove) == GameTracker.Outcome.RESYNCED
                && boardEq(b, tr.position()), "resync after long gap");

        // blank board is unreadable, not a crash
        int[] blank = snapshot(Position.fromFen("8/8/8/8/8/8/8/8 w - - 0 1"), true, 48, 9, -1, -1, true);
        check(br.read(blank, true) == null, "blank board rejected");

        // a position that is not the start position must be refused at learn time
        BoardReader br3 = new BoardReader();
        check(!br3.learn(snapshot(Position.fromFen("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"),
                true, 48, 9, -1, -1, false), true).ok, "non-start position refused at learn");
    }

    private static int[] toInts(Position p) {
        int[] a = new int[64];
        for (int i = 0; i < 64; i++) a[i] = p.sq[i];
        return a;
    }

    public static void main(String[] args) {
        long t0 = System.currentTimeMillis();
        perftSuite();
        System.out.println("perft done");
        engineSuite();
        readerSuite(true, 40, 17, 1, true);
        readerSuite(false, 64, 0, 2, true);
        readerSuite(true, 101, 23, 3, false);
        readerSuite(false, 33, 5, 4, true);
        scriptedSuite();
        System.out.println(checks + " checks, " + failures + " failures, " + (System.currentTimeMillis() - t0) + " ms");
        System.exit(failures == 0 ? 0 : 1);
    }
}
