package com.example.chessadvisor;

import android.app.Activity;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final int REQ_CAPTURE = 41;
    private static final int REQ_NOTIFY = 42;

    private RadioButton playWhite;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);
        root.setGravity(Gravity.TOP);

        TextView title = new TextView(this);
        title.setText("Chess Advisor");
        title.setTextSize(26f);
        root.addView(title);

        TextView steps = new TextView(this);
        steps.setText("1. Pick your colour and tap Start.\n"
                + "2. Open your chess app with a new game on the starting position.\n"
                + "3. In the floating panel tap Board and drag a box over the board, edge to edge.\n"
                + "4. Tap Learn. It copies the piece shapes from the start position.\n"
                + "5. Tap Auto. The best move for you shows in the panel on your turn.\n\n"
                + "Keep the panel off the board. Joining a game midway: tap Now, it reads the board "
                + "and assumes it is your move.");
        steps.setPadding(0, pad, 0, pad);
        root.addView(steps);

        RadioGroup group = new RadioGroup(this);
        playWhite = new RadioButton(this);
        playWhite.setText("I play White (my pieces at the bottom)");
        RadioButton playBlack = new RadioButton(this);
        playBlack.setText("I play Black (my pieces at the bottom)");
        group.addView(playWhite);
        group.addView(playBlack);
        playWhite.setChecked(true);
        root.addView(group);

        Button start = new Button(this);
        start.setText("Start");
        start.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                begin();
            }
        });
        root.addView(start);
        setContentView(root);
    }

    private void begin() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow \"Display over other apps\" for Chess Advisor, then tap Start again.",
                    Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIFY);
        }
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_CAPTURE) return;
        if (resultCode != RESULT_OK || data == null) {
            Toast.makeText(this, "Screen capture was not allowed.", Toast.LENGTH_LONG).show();
            return;
        }
        Intent svc = new Intent(this, AdvisorService.class);
        svc.putExtra(AdvisorService.EXTRA_CODE, resultCode);
        svc.putExtra(AdvisorService.EXTRA_DATA, data);
        svc.putExtra(AdvisorService.EXTRA_WHITE, playWhite.isChecked());
        startForegroundService(svc);
        moveTaskToBack(true);
    }
}
