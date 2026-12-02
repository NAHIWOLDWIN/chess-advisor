package com.example.chessadvisor;

import java.util.function.BooleanSupplier;

/** Iterative-deepening alpha-beta search with quiescence and a piece-square evaluation. */
final class Engine {
    static final int MATE = 30000;
    static final int INF = 32000;
    private static final int MAX_PLY = 120;
    private static final int[] VALUE = {0, 100, 320, 330, 500, 900, 0};

    private static final int[] PST_P = {
            0, 0, 0, 0, 0, 0, 0, 0,
            50, 50, 50, 50, 50, 50, 50, 50,
            10, 10, 20, 30, 30, 20, 10, 10,
            5, 5, 10, 25, 25, 10, 5, 5,
            0, 0, 0, 20, 20, 0, 0, 0,
            5, -5, -10, 0, 0, -10, -5, 5,
            5, 10, 10, -20, -20, 10, 10, 5,
            0, 0, 0, 0, 0, 0, 0, 0};
    private static final int[] PST_N = {
            -50, -40, -30, -30, -30, -30, -40, -50,
            -40, -20, 0, 0, 0, 0, -20, -40,
            -30, 0, 10, 15, 15, 10, 0, -30,
            -30, 5, 15, 20, 20, 15, 5, -30,
            -30, 0, 15, 20, 20, 15, 0, -30,
            -30, 5, 10, 15, 15, 10, 5, -30,
            -40, -20, 0, 5, 5, 0, -20, -40,
            -50, -40, -30, -30, -30, -30, -40, -50};
    private static final int[] PST_B = {
            -20, -10, -10, -10, -10, -10, -10, -20,
            -10, 0, 0, 0, 0, 0, 0, -10,
            -10, 0, 5, 10, 10, 5, 0, -10,
            -10, 5, 5, 10, 10, 5, 5, -10,
            -10, 0, 10, 10, 10, 10, 0, -10,
            -10, 10, 10, 10, 10, 10, 10, -10,
            -10, 5, 0, 0, 0, 0, 5, -10,
            -20, -10, -10, -10, -10, -10, -10, -20};
    private static final int[] PST_R = {
            0, 0, 0, 0, 0, 0, 0, 0,
            5, 10, 10, 10, 10, 10, 10, 5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            0, 0, 0, 5, 5, 0, 0, 0};
    private static final int[] PST_Q = {
            -20, -10, -10, -5, -5, -10, -10, -20,
            -10, 0, 0, 0, 0, 0, 0, -10,
            -10, 0, 5, 5, 5, 5, 0, -10,
            -5, 0, 5, 5, 5, 5, 0, -5,
            0, 0, 5, 5, 5, 5, 0, -5,
            -10, 5, 5, 5, 5, 5, 0, -10,
            -10, 0, 5, 0, 0, 0, 0, -10,
            -20, -10, -10, -5, -5, -10, -10, -20};
    private static final int[] PST_K_MID = {
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -20, -30, -30, -40, -40, -30, -30, -20,
            -10, -20, -20, -20, -20, -20, -20, -10,
            20, 20, 0, 0, 0, 0, 20, 20,
            20, 30, 10, 0, 0, 10, 30, 20};
    private static final int[] PST_K_END = {
            -50, -40, -30, -20, -20, -30, -40, -50,
            -30, -20, -10, 0, 0, -10, -20, -30,
            -30, -10, 20, 30, 30, 20, -10, -30,
            -30, -10, 30, 40, 40, 30, -10, -30,
            -30, -10, 30, 40, 40, 30, -10, -30,
            -30, -10, 20, 30, 30, 20, -10, -30,
            -30, -30, 0, 0, 0, 0, -30, -30,
            -50, -30, -30, -30, -30, -30, -30, -50};

    static final class Result {
        int move;
        int score;
        int depth;
        long nodes;
        boolean noMoves;
        boolean inCheck;
    }

    private final int[][] moveBuf = new int[MAX_PLY + 2][256];
    private final int[][] scoreBuf = new int[MAX_PLY + 2][256];
    private long nodes;
    private long deadline;
    private boolean aborted;
    private boolean canAbort;
    private BooleanSupplier cancel;

    Result search(Position root, long millis, BooleanSupplier cancelFlag) {
        cancel = cancelFlag;
        deadline = System.nanoTime() + millis * 1_000_000L;
        aborted = false;
        canAbort = false;
        nodes = 0;
        Result res = new Result();
        int[] moves = root.legalMoves();
        res.inCheck = root.inCheck();
        if (moves.length == 0) {
            res.noMoves = true;
            return res;
        }
        res.move = moves[0];
        for (int depth = 1; depth <= 40; depth++) {
            canAbort = depth > 1;
            int bestMove = 0, bestScore = -INF, alpha = -INF;
            for (int m : moves) {
                int sc = -negamax(root.play(m), depth - 1, -INF, -alpha, 1);
                if (aborted) break;
                if (sc > bestScore) {
                    bestScore = sc;
                    bestMove = m;
                    if (sc > alpha) alpha = sc;
                }
            }
            if (aborted) break;
            res.move = bestMove;
            res.score = bestScore;
            res.depth = depth;
            res.nodes = nodes;
            for (int i = 0; i < moves.length; i++) {
                if (moves[i] == bestMove) {
                    moves[i] = moves[0];
                    moves[0] = bestMove;
                    break;
                }
            }
            if (Math.abs(bestScore) >= MATE - 100) break;
            if (System.nanoTime() > deadline || cancel.getAsBoolean()) break;
        }
        res.nodes = nodes;
        return res;
    }

    private void checkStop() {
        if (canAbort && (System.nanoTime() > deadline || cancel.getAsBoolean())) aborted = true;
    }

    private int negamax(Position p, int depth, int alpha, int beta, int ply) {
        nodes++;
        if ((nodes & 2047) == 0) checkStop();
        if (aborted) return 0;
        if (p.halfmove >= 100) return 0;
        boolean inCheck = p.inCheck();
        if (inCheck && ply < MAX_PLY / 2) depth++;
        if (depth <= 0 || ply >= MAX_PLY) return quiesce(p, alpha, beta, ply);
        int[] mv = moveBuf[ply];
        int[] sc = scoreBuf[ply];
        int n = p.genPseudo(mv);
        for (int i = 0; i < n; i++) sc[i] = scoreMove(p, mv[i]);
        int best = -INF, legal = 0;
        for (int i = 0; i < n; i++) {
            pickBest(mv, sc, n, i);
            Position c = p.play(mv[i]);
            if (c.moverInCheck()) continue;
            legal++;
            int score = -negamax(c, depth - 1, -beta, -alpha, ply + 1);
            if (aborted) return 0;
            if (score > best) {
                best = score;
                if (score > alpha) {
                    alpha = score;
                    if (alpha >= beta) break;
                }
            }
        }
        if (legal == 0) return inCheck ? -MATE + ply : 0;
        return best;
    }

    private int quiesce(Position p, int alpha, int beta, int ply) {
        nodes++;
        if ((nodes & 2047) == 0) checkStop();
        if (aborted) return 0;
        int stand = evaluate(p);
        if (stand >= beta) return stand;
        if (stand > alpha) alpha = stand;
        if (ply >= MAX_PLY) return stand;
        int[] mv = moveBuf[ply];
        int[] sc = scoreBuf[ply];
        int n = p.genCaptures(mv);
        for (int i = 0; i < n; i++) sc[i] = scoreMove(p, mv[i]);
        for (int i = 0; i < n; i++) {
            pickBest(mv, sc, n, i);
            Position c = p.play(mv[i]);
            if (c.moverInCheck()) continue;
            int score = -quiesce(c, -beta, -alpha, ply + 1);
            if (aborted) return 0;
            if (score >= beta) return score;
            if (score > alpha) alpha = score;
        }
        return alpha;
    }

    private static int scoreMove(Position p, int m) {
        int from = m & 63, to = (m >> 6) & 63, promo = (m >> 12) & 7;
        int attacker = Position.type(p.sq[from]);
        int victim = Position.type(p.sq[to]);
        int s = 0;
        if (victim == 0 && attacker == Position.PAWN && (from & 7) != (to & 7)) victim = Position.PAWN;
        if (victim != 0) s += 10000 + VALUE[victim] * 10 - VALUE[attacker];
        if (promo != 0) s += 9000 + VALUE[promo];
        return s;
    }

    private static void pickBest(int[] mv, int[] sc, int n, int i) {
        int bi = i;
        for (int j = i + 1; j < n; j++) {
            if (sc[j] > sc[bi]) bi = j;
        }
        if (bi != i) {
            int tm = mv[i];
            mv[i] = mv[bi];
            mv[bi] = tm;
            int ts = sc[i];
            sc[i] = sc[bi];
            sc[bi] = ts;
        }
    }

    /** Score in centipawns from the side to move's point of view. */
    static int evaluate(Position p) {
        int npm = 0;
        for (int s = 0; s < 64; s++) {
            int t = Position.type(p.sq[s]);
            if (t != 0 && t != Position.PAWN && t != Position.KING) npm += VALUE[t];
        }
        boolean endgame = npm <= 2600;
        int score = 0;
        for (int s = 0; s < 64; s++) {
            int code = p.sq[s];
            if (code == 0) continue;
            int t = Position.type(code);
            boolean white = Position.isWhite(code);
            int idx = white ? (7 - (s >> 3)) * 8 + (s & 7) : s;
            int v = VALUE[t] + pst(t, idx, endgame);
            score += white ? v : -v;
        }
        return p.whiteToMove ? score : -score;
    }

    private static int pst(int t, int idx, boolean endgame) {
        switch (t) {
            case Position.PAWN:
                return PST_P[idx];
            case Position.KNIGHT:
                return PST_N[idx];
            case Position.BISHOP:
                return PST_B[idx];
            case Position.ROOK:
                return PST_R[idx];
            case Position.QUEEN:
                return PST_Q[idx];
            default:
                return endgame ? PST_K_END[idx] : PST_K_MID[idx];
        }
    }
}
