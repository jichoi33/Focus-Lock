package com.focuslock.app;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

final class BlockCover extends ScrollView {
    private final LinearLayout content;
    private final TextView heading;
    private final TextView deadline;
    private final TextView detail;
    private final Button stopTest;
    boolean website;
    String appPackage;
    String appTitle;

    private final Runnable onBack;

    BlockCover(Context context, Runnable onBack, Runnable endTest) {
        super(context);
        this.onBack = onBack;
        setFillViewport(true);
        setFocusableInTouchMode(true);
        setClickable(true);

        content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(dp(24), dp(28), dp(24), dp(28));
        addView(content, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        ImageView icon = new ImageView(getContext());
        icon.setImageResource(R.drawable.ic_focus);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        content.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));

        heading = addText(30, 16);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        deadline = addText(16, 8);
        deadline.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        detail = addText(15, 8);

        stopTest = addButton("End test", endTest, 24);
        updateAppearance(getResources().getConfiguration());
    }

    void updateMessage(String title, String reason, String until, boolean site, boolean testing) {
        updateText(heading, title);
        updateText(deadline, until);
        deadline.setVisibility(until.isEmpty() ? GONE : VISIBLE);
        updateText(detail, testing ? (reason.isEmpty() ? "Soft Lock test" : "Soft Lock test\n" + reason) : reason);
        detail.setVisibility(detail.length() == 0 ? GONE : VISIBLE);
        stopTest.setVisibility(testing ? VISIBLE : GONE);
        website = site;
    }

    void updateAppearance(Configuration configuration) {
        boolean dark = (configuration.uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                dark ? new int[]{0xff101727, 0xff172139, 0xff191d2e}
                     : new int[]{0xffedf3ff, 0xfff9fbff, 0xffe6edfc}));
        heading.setTextColor(dark ? 0xfff1f2f5 : 0xff142038);
        deadline.setTextColor(dark ? 0xffa9c7ff : 0xff173f87);
        detail.setTextColor(dark ? 0xffc1c3cb : 0xff555e70);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(dark ? 0xffa9c7ff : 0xff1659cd);
        shape.setCornerRadius(dp(16));
        stopTest.setTextColor(dark ? 0xff102e62 : 0xffffffff);
        stopTest.setBackground(new RippleDrawable(ColorStateList.valueOf(dark ? 0x33ffffff : 0x26000000),
                shape, null));
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (event.getAction() == KeyEvent.ACTION_UP) onBack.run();
            return true;
        }
        // Let the user navigate overlay buttons with a hardware keyboard.
        super.dispatchKeyEvent(event);
        return true;
    }

    private TextView addText(int size, int topMargin) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(topMargin);
        content.addView(view, params);
        return view;
    }

    private Button addButton(String text, Runnable action, int topMargin) {
        Button button = new Button(getContext());
        button.setAllCaps(false);
        button.setText(text);
        button.setElevation(0);
        button.setStateListAnimator(null);
        button.setMinHeight(dp(48));
        button.setOnClickListener(view -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                dp(224), LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(topMargin);
        content.addView(button, params);
        return button;
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    private void updateText(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }
}
