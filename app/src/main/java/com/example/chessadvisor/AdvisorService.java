package com.example.chessadvisor;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Foreground service: captures the screen, reads the chess board from the chosen region,
 * tracks the game and shows the best move for the person's colour in a floating panel.
 */
public final class AdvisorService extends Service {
    static final String EXTRA_CODE = "code";
    static final String EXTRA_DATA = "data";
    static final String EXTRA_WHITE = "white";

    private static final int NOTIFICATION_ID = 7;
    private static final String CHANNEL_ID = "advisor";
    private static final long TICK_MS = 700;
    private static final long THINK_MS = 1500;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final BoardReader boardReader = new BoardReader();
    private final GameTracker tracker = new GameTracker();

    private WindowManager windowManager;
    private HandlerThread captureThread;
    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;

    private LinearLayout panel;
    private TextView statusView;
    private Button autoButton;
    private Button colourButton;
    private BoardSelectView selectView;

    private volatile Rect region;
    private volatile int[] latestSnapshot;
    private volatile int searchGeneration;
    private boolean iAmWhite = true;
    private boolean auto;
    private boolean shutDown;
    private int[] previousRead;
    private int[] lastProcessed;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || projection != null) return START_NOT_STICKY;
        int code = intent.getIntExtra(EXTRA_CODE, 0);
        Intent data = intent.getParcelableExtra(EXTRA_DATA);
        iAmWhite = intent.getBooleanExtra(EXTRA_WHITE, true);
        if (data == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startAsForeground();
        windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        try {
            startCapture(code, data);
        } catch (RuntimeException e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        buildPanel();
        setStatus("Tap Board, drag a box over the board, then tap Learn on the starting position. Playing "
                + (iAmWhite ? "White." : "Black."));
        return START_NOT_STICKY;
    }

    private void startAsForeground() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL_ID, "Chess Advisor",
                NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Chess Advisor is running")
                .setContentText("Reading the screen for chess moves")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, n);
        }
    }

    private void startCapture(int resultCode, Intent data) {
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        projection = mpm.getMediaProjection(resultCode, data);
        projection.registerCallback(new MediaProjection.Callback() {
            @Override
            public void onStop() {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        shutdown();
                    }
                });
            }
        }, ui);
        DisplayMetrics dm = new DisplayMetrics();
        DisplayManager dmgr = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        dmgr.getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(dm);
        captureThread = new HandlerThread("capture");
        captureThread.start();
        Handler captureHandler = new Handler(captureThread.getLooper());
        imageReader = ImageReader.newInstance(dm.widthPixels, dm.heightPixels, PixelFormat.RGBA_8888, 2);
        imageReader.setOnImageAvailableListener(new ImageReader.OnImageAvailableListener() {
            @Override
            public void onImageAvailable(ImageReader reader) {
                onFrame(reader);
            }
        }, captureHandler);
        virtualDisplay = projection.createVirtualDisplay("chess-advisor", dm.widthPixels, dm.heightPixels,
                dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, imageReader.getSurface(),
                null, captureHandler);
    }

    /** Runs on the capture thread: keeps a fresh board snapshot of the chosen region. */
    private void onFrame(ImageReader reader) {
        Image image = null;
        try {
            image = reader.acquireLatestImage();
            if (image == null) return;
            Rect box = region;
            if (box == null) return;
            final int width = image.getWidth(), height = image.getHeight();
            final Image.Plane plane = image.getPlanes()[0];
            final ByteBuffer buffer = plane.getBuffer();
            final int rowStride = plane.getRowStride(), pixelStride = plane.getPixelStride();
            int left = Math.max(0, box.left), top = Math.max(0, box.top);
            int right = Math.min(width, box.right), bottom = Math.min(height, box.bottom);
            if (right - left < 64 || bottom - top < 64) return;
            latestSnapshot = BoardReader.sample(new BoardReader.Pixels() {
                @Override
                public int argb(int x, int y) {
                    int cx = Math.min(width - 1, Math.max(0, x));
                    int cy = Math.min(height - 1, Math.max(0, y));
                    int off = cy * rowStride + cx * pixelStride;
                    return 0xFF000000 | ((buffer.get(off) & 0xFF) << 16)
                            | ((buffer.get(off + 1) & 0xFF) << 8) | (buffer.get(off + 2) & 0xFF);
                }
            }, left, top, right - left, bottom - top);
        } catch (RuntimeException ignored) {
            // a bad frame is skipped; the next one replaces it
        } finally {
            if (image != null) image.close();
        }
    }

    // ---- floating panel ---------------------------------------------------------------

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    private Button button(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(12f);
        b.setAllCaps(false);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setOnClickListener(l);
        return b;
    }

    private void buildPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(0xEE101418);
        panel.setPadding(dp(8), dp(4), dp(8), dp(8));

        final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(300), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = dp(8);
        lp.y = dp(80);

        TextView handle = new TextView(this);
        handle.setText("Chess Advisor  (drag here)");
        handle.setTextColor(0xFF9AA4AF);
        handle.setTextSize(12f);
        handle.setPadding(0, dp(4), 0, dp(4));
        handle.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private int startX, startY;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = lp.x;
                        startY = lp.y;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        lp.x = startX + (int) (e.getRawX() - downX);
                        lp.y = startY + (int) (e.getRawY() - downY);
                        windowManager.updateViewLayout(panel, lp);
                        return true;
                    default:
                        return true;
                }
            }
        });
        panel.addView(handle);

        statusView = new TextView(this);
        statusView.setTextColor(0xFFFFFFFF);
        statusView.setTextSize(15f);
        statusView.setPadding(0, dp(2), 0, dp(6));
        panel.addView(statusView);

        LinearLayout rowOne = new LinearLayout(this);
        rowOne.setOrientation(LinearLayout.HORIZONTAL);
        rowOne.addView(button("Board", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                beginSelectBoard();
            }
        }));
        rowOne.addView(button("Learn", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                learn();
            }
        }));
        autoButton = button("Auto: off", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleAuto();
            }
        });
        rowOne.addView(autoButton);
        panel.addView(rowOne);

        LinearLayout rowTwo = new LinearLayout(this);
        rowTwo.setOrientation(LinearLayout.HORIZONTAL);
        rowTwo.addView(button("Now", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                process(true);
            }
        }));
        colourButton = button(iAmWhite ? "I'm White" : "I'm Black", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleColour();
            }
        });
        rowTwo.addView(colourButton);
        rowTwo.addView(button("Quit", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shutdown();
            }
        }));
        panel.addView(rowTwo);

        windowManager.addView(panel, lp);
    }

    private void setStatus(final String text) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (statusView != null && !shutDown) statusView.setText(text);
            }
        });
    }

    // ---- actions ------------------------------------------------------------------------

    private void beginSelectBoard() {
        if (selectView != null) return;
        selectView = new BoardSelectView(this, new BoardSelectView.Listener() {
            @Override
            public void onSelected(Rect screenRect) {
                if (screenRect != null) {
                    latestSnapshot = null;
                    previousRead = null;
                    lastProcessed = null;
                    region = screenRect;
                }
                if (selectView != null) {
                    windowManager.removeView(selectView);
                    selectView = null;
                }
                if (screenRect == null) {
                    setStatus("Box too small, tap Board and try again.");
                    return;
                }
                setStatus("Board box set. Put the starting position on screen and tap Learn.");
            }
        });
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        windowManager.addView(selectView, lp);
    }

    private void learn() {
        int[] snap = latestSnapshot;
        if (region == null) {
            setStatus("Set the board box first (tap Board).");
            return;
        }
        if (snap == null) {
            setStatus("No frame from the screen yet. Wait a second and tap Learn again.");
            return;
        }
        BoardReader.LearnResult r = boardReader.learn(snap, iAmWhite);
        if (r.ok) {
            tracker.reset();
            previousRead = null;
            lastProcessed = null;
            setStatus(r.message + " Tap Auto, or Now to read the board once.");
        } else {
            setStatus(r.message);
        }
    }

    private void toggleAuto() {
        auto = !auto;
        autoButton.setText(auto ? "Auto: on" : "Auto: off");
        if (auto) {
            ui.post(tick);
        } else {
            searchGeneration++;
        }
    }

    private void toggleColour() {
        iAmWhite = !iAmWhite;
        colourButton.setText(iAmWhite ? "I'm White" : "I'm Black");
        tracker.reset();
        previousRead = null;
        lastProcessed = null;
        setStatus("Playing " + (iAmWhite ? "White" : "Black")
                + ". My pieces must be at the bottom of the screen. Piece shapes are kept; if the board is "
                + "flipped between games, tap Learn on a fresh start position.");
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!auto || shutDown) return;
            process(false);
            ui.postDelayed(this, TICK_MS);
        }
    };

    /** Reads the board and, when it is the person's turn, starts a search. Runs on the main thread. */
    private void process(boolean force) {
        int[] snap = latestSnapshot;
        if (!boardReader.isLearned() || snap == null) {
            setStatus("Set the board box and Learn first.");
            return;
        }
        int[] board = boardReader.read(snap, iAmWhite);
        if (board == null) {
            previousRead = null;
            if (force || !auto) setStatus("Can't read the board: " + boardReader.lastError());
            return;
        }
        if (!force) {
            if (previousRead == null || !Arrays.equals(previousRead, board)) {
                previousRead = board;
                return;
            }
            if (Arrays.equals(lastProcessed, board)) return;
        }
        previousRead = board;
        lastProcessed = board;
        String note = "";
        if (force) {
            tracker.forceResync(board, iAmWhite);
            note = " (assumed your move)";
        } else if (tracker.update(board, iAmWhite) == GameTracker.Outcome.RESYNCED) {
            note = " (lost the move trail, castling guessed)";
        }
        Position p = tracker.position();
        if (p.whiteToMove != iAmWhite) {
            searchGeneration++;
            setStatus("Opponent to move.");
            return;
        }
        analyse(p, note);
    }

    private void analyse(final Position p, final String note) {
        final int generation = ++searchGeneration;
        setStatus("Thinking...");
        worker.execute(new Runnable() {
            @Override
            public void run() {
                Engine.Result r = new Engine().search(p, THINK_MS, new java.util.function.BooleanSupplier() {
                    @Override
                    public boolean getAsBoolean() {
                        return generation != searchGeneration;
                    }
                });
                if (generation != searchGeneration) return;
                setStatus(describe(p, r) + note);
            }
        });
    }

    private static String describe(Position p, Engine.Result r) {
        if (r.noMoves) return r.inCheck ? "Checkmate, no legal moves." : "Stalemate, no legal moves.";
        String eval;
        if (Math.abs(r.score) >= Engine.MATE - 100) {
            int movesToMate = (Engine.MATE - Math.abs(r.score) + 1) / 2;
            eval = (r.score > 0 ? "you mate in " : "you get mated in ") + movesToMate;
        } else {
            eval = String.format(Locale.US, "eval %+.2f", r.score / 100.0);
        }
        return "Best: " + p.describe(r.move) + "\n" + eval + ", depth " + r.depth;
    }

    private void shutdown() {
        if (shutDown) return;
        shutDown = true;
        auto = false;
        searchGeneration++;
        ui.removeCallbacksAndMessages(null);
        try {
            if (selectView != null) windowManager.removeView(selectView);
        } catch (RuntimeException ignored) {
            // view already gone
        }
        try {
            if (panel != null) windowManager.removeView(panel);
        } catch (RuntimeException ignored) {
            // view already gone
        }
        selectView = null;
        panel = null;
        if (virtualDisplay != null) virtualDisplay.release();
        if (imageReader != null) {
            imageReader.setOnImageAvailableListener(null, null);
            imageReader.close();
        }
        if (projection != null) projection.stop();
        if (captureThread != null) captureThread.quitSafely();
        worker.shutdownNow();
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        shutdown();
        super.onDestroy();
    }
}
