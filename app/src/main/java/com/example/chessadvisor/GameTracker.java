package com.example.chessadvisor;

/**
 * Follows the game from the starting position by finding which legal moves turn the previously
 * known position into the board now on screen. That recovers side to move, castling rights and
 * en passant, none of which a screenshot shows.
 */
final class GameTracker {
    enum Outcome { NO_CHANGE, ADVANCED, RESYNCED }

    private static final int MAX_PLIES = 3;

    private Position pos = Position.start();
    private int lastPlies;

    Position position() {
        return pos;
    }

    int lastPlies() {
        return lastPlies;
    }

    void reset() {
        pos = Position.start();
        lastPlies = 0;
    }

    /** Discards history and rebuilds from the board, with the given side to move. */
    void forceResync(int[] board, boolean whiteToMove) {
        pos = Position.fromBoard(board, whiteToMove);
        lastPlies = 0;
    }

    Outcome update(int[] board, boolean iAmWhite) {
        if (BoardReader.sameAsPosition(board, pos)) return Outcome.NO_CHANGE;
        for (int depth = 1; depth <= MAX_PLIES; depth++) {
            int[] path = find(pos, board, depth);
            if (path != null) {
                for (int m : path) pos = pos.play(m);
                lastPlies = path.length;
                return Outcome.ADVANCED;
            }
        }
        forceResync(board, iAmWhite);
        return Outcome.RESYNCED;
    }

    private static int[] find(Position from, int[] board, int depth) {
        for (int m : from.legalMoves()) {
            Position c = from.play(m);
            if (depth == 1) {
                if (BoardReader.sameAsPosition(board, c)) return new int[]{m};
            } else {
                int[] rest = find(c, board, depth - 1);
                if (rest != null) {
                    int[] path = new int[rest.length + 1];
                    path[0] = m;
                    System.arraycopy(rest, 0, path, 1, rest.length);
                    return path;
                }
            }
        }
        return null;
    }
}
