package com.focuslock.app;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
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
    private final View landscapeSpace;
    private final ImageView icon;
    private boolean dark;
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
        setWillNotDraw(false);
        setVerticalScrollBarEnabled(false);
        setFocusableInTouchMode(true);
        setClickable(true);

        content = new LinearLayout(getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(dp(24), dp(28), dp(24), dp(28));
        addView(content, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        content.addView(new View(context), new LinearLayout.LayoutParams(0, 0, .34f));
        icon = new ImageView(getContext());
        icon.setImageResource(R.drawable.ic_cover_lock);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setPadding(dp(19), dp(19), dp(19), dp(19));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        content.addView(icon, new LinearLayout.LayoutParams(dp(78), dp(78)));

        heading = addText(29, 18);
        heading.setLetterSpacing(-.025f);
        heading.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_BALANCED);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        if (android.os.Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        deadline = addText(16, 8);
        deadline.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        detail = addText(15, 8);

        stopTest = addButton("End test", endTest, 24);
        landscapeSpace = new View(context);
        content.addView(landscapeSpace, new LinearLayout.LayoutParams(0, 0, .66f));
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

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        BlockBackdrop.draw(canvas, getWidth(), getHeight(), landscapeSpace.getHeight(),
                getResources().getDisplayMetrics().density, dark);
    }

    void updateAppearance(Configuration configuration) {
        dark = (configuration.uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        setBackgroundColor(dark ? 0xff0d1729 : 0xfff4f7fd);
        GradientDrawable seal = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                dark ? new int[]{0xff304e7d, 0xff1a2e51} : new int[]{0xffffffff, 0xffd6e7ff});
        seal.setShape(GradientDrawable.OVAL);
        seal.setStroke(dp(1), dark ? 0x665d94dc : 0xccffffff);
        icon.setBackground(seal);
        icon.setColorFilter(dark ? 0xffc8e3ff : 0xff2459b7);
        invalidate();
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
