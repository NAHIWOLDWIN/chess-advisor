package com.example.chessadvisor;

import java.util.Arrays;

/**
 * Chess position and rules. Squares are 0..63 with a1 = 0, b1 = 1, ..., h8 = 63.
 * Piece codes: 0 empty, 1..6 white P N B R Q K, 7..12 black P N B R Q K.
 * Move encoding: from | (to << 6) | (promoType << 12), promoType 0 or 2..5 (N B R Q).
 */
final class Position {
    static final int EMPTY = 0, WP = 1, WN = 2, WB = 3, WR = 4, WQ = 5, WK = 6,
            BP = 7, BN = 8, BB = 9, BR = 10, BQ = 11, BK = 12;
    static final int PAWN = 1, KNIGHT = 2, BISHOP = 3, ROOK = 4, QUEEN = 5, KING = 6;
    static final int CR_WK = 1, CR_WQ = 2, CR_BK = 4, CR_BQ = 8;

    private static final int[] KN_DF = {1, 2, 2, 1, -1, -2, -2, -1};
    private static final int[] KN_DR = {2, 1, -1, -2, -2, -1, 1, 2};
    private static final int[] K_DF = {1, 1, 1, 0, 0, -1, -1, -1};
    private static final int[] K_DR = {1, 0, -1, 1, -1, 1, 0, -1};
    private static final int[] DG_DF = {1, 1, -1, -1};
    private static final int[] DG_DR = {1, -1, 1, -1};
    private static final int[] OR_DF = {1, -1, 0, 0};
    private static final int[] OR_DR = {0, 0, 1, -1};
    private static final String[] NAMES = {"", "Pawn", "Knight", "Bishop", "Rook", "Queen", "King"};

    final byte[] sq = new byte[64];
    boolean whiteToMove = true;
    int castle;
    int ep = -1;
    int halfmove;
    private final int[] ksq = {-1, -1};

    private Position() {
    }

    static boolean isWhite(int p) {
        return p >= WP && p <= WK;
    }

    static int type(int p) {
        return p == 0 ? 0 : (p - 1) % 6 + 1;
    }

    static int piece(int type, boolean white) {
        return white ? type : type + 6;
    }

    static String squareName(int s) {
        return "" + (char) ('a' + (s & 7)) + (char) ('1' + (s >> 3));
    }

    static Position start() {
        return fromFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1");
    }

    static Position fromFen(String fen) {
        String[] parts = fen.trim().split("\\s+");
        Position p = new Position();
        String[] rows = parts[0].split("/");
        for (int i = 0; i < 8; i++) {
            int rank = 7 - i;
            int file = 0;
            for (char ch : rows[i].toCharArray()) {
                if (Character.isDigit(ch)) {
                    file += ch - '0';
                } else {
                    int code = "PNBRQKpnbrqk".indexOf(ch) + 1;
                    p.sq[rank * 8 + file] = (byte) code;
                    file++;
                }
            }
        }
        p.whiteToMove = parts.length < 2 || parts[1].equals("w");
        if (parts.length > 2) {
            String c = parts[2];
            if (c.indexOf('K') >= 0) p.castle |= CR_WK;
            if (c.indexOf('Q') >= 0) p.castle |= CR_WQ;
            if (c.indexOf('k') >= 0) p.castle |= CR_BK;
            if (c.indexOf('q') >= 0) p.castle |= CR_BQ;
        }
        if (parts.length > 3 && !parts[3].equals("-")) {
            p.ep = (parts[3].charAt(1) - '1') * 8 + (parts[3].charAt(0) - 'a');
        }
        if (parts.length > 4) p.halfmove = Integer.parseInt(parts[4]);
        p.findKings();
        return p;
    }

    /** Builds a position from a bare piece array; castling rights are guessed from home squares. */
    static Position fromBoard(int[] board, boolean whiteToMove) {
        Position p = new Position();
        for (int i = 0; i < 64; i++) p.sq[i] = (byte) board[i];
        p.whiteToMove = whiteToMove;
        if (p.sq[4] == WK && p.sq[7] == WR) p.castle |= CR_WK;
        if (p.sq[4] == WK && p.sq[0] == WR) p.castle |= CR_WQ;
        if (p.sq[60] == BK && p.sq[63] == BR) p.castle |= CR_BK;
        if (p.sq[60] == BK && p.sq[56] == BR) p.castle |= CR_BQ;
        p.findKings();
        return p;
    }

    private void findKings() {
        ksq[0] = -1;
        ksq[1] = -1;
        for (int s = 0; s < 64; s++) {
            if (sq[s] == WK) ksq[0] = s;
            else if (sq[s] == BK) ksq[1] = s;
        }
    }

    String fen() {
        StringBuilder sb = new StringBuilder();
        for (int rank = 7; rank >= 0; rank--) {
            int empty = 0;
            for (int file = 0; file < 8; file++) {
                int code = sq[rank * 8 + file];
                if (code == 0) {
                    empty++;
                } else {
                    if (empty > 0) sb.append(empty);
                    empty = 0;
                    sb.append(".PNBRQKpnbrqk".charAt(code));
                }
            }
            if (empty > 0) sb.append(empty);
            if (rank > 0) sb.append('/');
        }
        sb.append(whiteToMove ? " w " : " b ");
        if (castle == 0) sb.append('-');
        if ((castle & CR_WK) != 0) sb.append('K');
        if ((castle & CR_WQ) != 0) sb.append('Q');
        if ((castle & CR_BK) != 0) sb.append('k');
        if ((castle & CR_BQ) != 0) sb.append('q');
        sb.append(' ').append(ep < 0 ? "-" : squareName(ep));
        sb.append(' ').append(halfmove).append(" 1");
        return sb.toString();
    }

    boolean attacked(int s, boolean byWhite) {
        int f = s & 7, r = s >> 3;
        int pr = byWhite ? r - 1 : r + 1;
        if (pr >= 0 && pr < 8) {
            int pawn = piece(PAWN, byWhite);
            if (f > 0 && sq[pr * 8 + f - 1] == pawn) return true;
            if (f < 7 && sq[pr * 8 + f + 1] == pawn) return true;
        }
        int knight = piece(KNIGHT, byWhite);
        for (int k = 0; k < 8; k++) {
            int nf = f + KN_DF[k], nr = r + KN_DR[k];
            if (nf >= 0 && nf < 8 && nr >= 0 && nr < 8 && sq[nr * 8 + nf] == knight) return true;
        }
        int king = piece(KING, byWhite);
        for (int k = 0; k < 8; k++) {
            int nf = f + K_DF[k], nr = r + K_DR[k];
            if (nf >= 0 && nf < 8 && nr >= 0 && nr < 8 && sq[nr * 8 + nf] == king) return true;
        }
        int bishop = piece(BISHOP, byWhite), rook = piece(ROOK, byWhite), queen = piece(QUEEN, byWhite);
        for (int k = 0; k < 4; k++) {
            int nf = f + DG_DF[k], nr = r + DG_DR[k];
            while (nf >= 0 && nf < 8 && nr >= 0 && nr < 8) {
                int p = sq[nr * 8 + nf];
                if (p != 0) {
                    if (p == bishop || p == queen) return true;
                    break;
                }
                nf += DG_DF[k];
                nr += DG_DR[k];
            }
        }
        for (int k = 0; k < 4; k++) {
            int nf = f + OR_DF[k], nr = r + OR_DR[k];
            while (nf >= 0 && nf < 8 && nr >= 0 && nr < 8) {
                int p = sq[nr * 8 + nf];
                if (p != 0) {
                    if (p == rook || p == queen) return true;
                    break;
                }
                nf += OR_DF[k];
                nr += OR_DR[k];
            }
        }
        return false;
    }

    boolean inCheck() {
        int k = ksq[whiteToMove ? 0 : 1];
        return k >= 0 && attacked(k, !whiteToMove);
    }

    /** True when the side that just moved left its own king attacked. */
    boolean moverInCheck() {
        boolean mover = !whiteToMove;
        int k = ksq[mover ? 0 : 1];
        return k >= 0 && attacked(k, whiteToMove);
    }

    int genPseudo(int[] out) {
        return gen(out, false);
    }

    int genCaptures(int[] out) {
        return gen(out, true);
    }

    private int addPromos(int[] out, int n, int from, int to, boolean queenOnly) {
        out[n++] = from | (to << 6) | (QUEEN << 12);
        if (!queenOnly) {
            out[n++] = from | (to << 6) | (ROOK << 12);
            out[n++] = from | (to << 6) | (BISHOP << 12);
            out[n++] = from | (to << 6) | (KNIGHT << 12);
        }
        return n;
    }

    private int gen(int[] out, boolean capsOnly) {
        int n = 0;
        boolean w = whiteToMove;
        for (int s = 0; s < 64; s++) {
            int p = sq[s];
            if (p == 0 || isWhite(p) != w) continue;
            int t = type(p), f = s & 7, r = s >> 3;
            if (t == PAWN) {
                int dir = w ? 1 : -1, promoRank = w ? 7 : 0, startRank = w ? 1 : 6;
                int nr = r + dir;
                if (nr < 0 || nr > 7) continue;
                int to = nr * 8 + f;
                if (sq[to] == 0) {
                    if (nr == promoRank) {
                        n = addPromos(out, n, s, to, capsOnly);
                    } else if (!capsOnly) {
                        out[n++] = s | (to << 6);
                        int to2 = to + 8 * dir;
                        if (r == startRank && sq[to2] == 0) out[n++] = s | (to2 << 6);
                    }
                }
                for (int df = -1; df <= 1; df += 2) {
                    int nf = f + df;
                    if (nf < 0 || nf > 7) continue;
                    int cto = nr * 8 + nf;
                    int target = sq[cto];
                    if (target != 0 && isWhite(target) != w) {
                        if (nr == promoRank) n = addPromos(out, n, s, cto, capsOnly);
                        else out[n++] = s | (cto << 6);
                    } else if (target == 0 && cto == ep) {
                        out[n++] = s | (cto << 6);
                    }
                }
            } else if (t == KNIGHT || t == KING) {
                int[] dfs = t == KNIGHT ? KN_DF : K_DF;
                int[] drs = t == KNIGHT ? KN_DR : K_DR;
                for (int k = 0; k < 8; k++) {
                    int nf = f + dfs[k], nr = r + drs[k];
                    if (nf < 0 || nf > 7 || nr < 0 || nr > 7) continue;
                    int to = nr * 8 + nf;
                    int tp = sq[to];
                    if (tp == 0 ? !capsOnly : isWhite(tp) != w) out[n++] = s | (to << 6);
                }
                if (t == KING && !capsOnly) {
                    if (w && s == 4) {
                        if ((castle & CR_WK) != 0 && sq[7] == WR && sq[5] == 0 && sq[6] == 0
                                && !attacked(4, false) && !attacked(5, false) && !attacked(6, false)) {
                            out[n++] = 4 | (6 << 6);
                        }
                        if ((castle & CR_WQ) != 0 && sq[0] == WR && sq[1] == 0 && sq[2] == 0 && sq[3] == 0
                                && !attacked(4, false) && !attacked(3, false) && !attacked(2, false)) {
                            out[n++] = 4 | (2 << 6);
                        }
                    } else if (!w && s == 60) {
                        if ((castle & CR_BK) != 0 && sq[63] == BR && sq[61] == 0 && sq[62] == 0
                                && !attacked(60, true) && !attacked(61, true) && !attacked(62, true)) {
                            out[n++] = 60 | (62 << 6);
                        }
                        if ((castle & CR_BQ) != 0 && sq[56] == BR && sq[57] == 0 && sq[58] == 0 && sq[59] == 0
                                && !attacked(60, true) && !attacked(59, true) && !attacked(58, true)) {
                            out[n++] = 60 | (58 << 6);
                        }
                    }
                }
            } else {
                boolean diag = t == BISHOP || t == QUEEN;
                boolean orth = t == ROOK || t == QUEEN;
                for (int pass = 0; pass < 2; pass++) {
                    if (pass == 0 && !diag) continue;
                    if (pass == 1 && !orth) continue;
                    int[] dfs = pass == 0 ? DG_DF : OR_DF;
                    int[] drs = pass == 0 ? DG_DR : OR_DR;
                    for (int k = 0; k < 4; k++) {
                        int nf = f + dfs[k], nr = r + drs[k];
                        while (nf >= 0 && nf < 8 && nr >= 0 && nr < 8) {
                            int to = nr * 8 + nf;
                            int tp = sq[to];
                            if (tp == 0) {
                                if (!capsOnly) out[n++] = s | (to << 6);
                            } else {
                                if (isWhite(tp) != w) out[n++] = s | (to << 6);
                                break;
                            }
                            nf += dfs[k];
                            nr += drs[k];
                        }
                    }
                }
            }
        }
        return n;
    }

    int[] legalMoves() {
        int[] buf = new int[256];
        int n = genPseudo(buf);
        int[] res = new int[n];
        int c = 0;
        for (int i = 0; i < n; i++) {
            if (!play(buf[i]).moverInCheck()) res[c++] = buf[i];
        }
        return Arrays.copyOf(res, c);
    }

    Position play(int m) {
        int from = m & 63, to = (m >> 6) & 63, promo = (m >> 12) & 7;
        Position n = new Position();
        System.arraycopy(sq, 0, n.sq, 0, 64);
        n.castle = castle;
        n.ksq[0] = ksq[0];
        n.ksq[1] = ksq[1];
        int p = sq[from], cap = sq[to], t = type(p);
        boolean white = isWhite(p);
        n.sq[from] = 0;
        n.halfmove = (t == PAWN || cap != 0) ? 0 : halfmove + 1;
        n.ep = -1;
        if (t == PAWN) {
            if (cap == 0 && (from & 7) != (to & 7)) {
                n.sq[white ? to - 8 : to + 8] = 0;
            }
            if (Math.abs(to - from) == 16) n.ep = (from + to) / 2;
        }
        if (t == KING) {
            n.ksq[white ? 0 : 1] = to;
            if (Math.abs(to - from) == 2) {
                if (to > from) {
                    n.sq[to - 1] = n.sq[to + 1];
                    n.sq[to + 1] = 0;
                } else {
                    n.sq[to + 1] = n.sq[to - 2];
                    n.sq[to - 2] = 0;
                }
            }
            n.castle &= white ? ~(CR_WK | CR_WQ) : ~(CR_BK | CR_BQ);
        }
        n.sq[to] = (byte) (promo != 0 ? piece(promo, white) : p);
        if (from == 0 || to == 0) n.castle &= ~CR_WQ;
        if (from == 7 || to == 7) n.castle &= ~CR_WK;
        if (from == 56 || to == 56) n.castle &= ~CR_BQ;
        if (from == 63 || to == 63) n.castle &= ~CR_BK;
        n.whiteToMove = !whiteToMove;
        return n;
    }

    static String moveString(int m) {
        String s = squareName(m & 63) + squareName((m >> 6) & 63);
        int promo = (m >> 12) & 7;
        return promo == 0 ? s : s + "  nbrq".charAt(promo);
    }

    /** Human-readable form of a move that is legal in this position, e.g. "Knight g1 -> f3". */
    String describe(int m) {
        int from = m & 63, to = (m >> 6) & 63, promo = (m >> 12) & 7;
        int t = type(sq[from]);
        StringBuilder sb = new StringBuilder();
        sb.append(NAMES[t]).append(' ').append(squareName(from)).append(" -> ").append(squareName(to));
        if (promo != 0) sb.append(" promoting to ").append(NAMES[promo]);
        if (t == KING && Math.abs(to - from) == 2) sb.append(to > from ? " (castles short)" : " (castles long)");
        if (sq[to] != 0 || (t == PAWN && (from & 7) != (to & 7))) sb.append(" (captures)");
        return sb.toString();
    }
}
