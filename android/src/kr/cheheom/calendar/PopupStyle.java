package kr.cheheom.calendar;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

final class PopupStyle {
    static void show(AlertDialog dialog, boolean dark, int surface) {
        Context context = dialog.getContext();
        dialog.getWindow().setBackgroundDrawable(new InsetDrawable(roundedSurface(context, surface), dp(context, 8)));
        dialog.getWindow().getDecorView().setClipToOutline(true);
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        int titleId = context.getResources().getIdentifier("alertTitle", "id", "android");
        if (titleId != 0 && dialog.findViewById(titleId) instanceof TextView) {
            title(dialog.findViewById(titleId));
        }
        TextView message = dialog.findViewById(android.R.id.message);
        if (message != null) {
            CharSequence original = message.getText();
            if (original != null) {
                String arranged = sentences(original.toString());
                if (!arranged.contentEquals(original)) message.setText(arranged);
            }
            message.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_HIGH_QUALITY);
            message.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        }
        for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL}) {
            Button action = dialog.getButton(which);
            if (action == null || action.getVisibility() != android.view.View.VISIBLE) continue;
            boolean primary = which == AlertDialog.BUTTON_POSITIVE && !"닫기".contentEquals(action.getText())
                && !"취소".contentEquals(action.getText());
            button(action, primary, dark, true);
        }
    }

    static GradientDrawable roundedSurface(Context context, int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(context, 12));
        return background;
    }

    static String sentences(String message) {
        return message.replaceAll("(?<=[.!?])[ \\t]+(?=[가-힣])", "\n");
    }

    static void title(TextView title) {
        title.setTypeface(title.getResources().getFont(R.font.pretendard_semibold));
    }

    static void button(Button action, boolean primary, boolean dark, boolean inset) {
        Context context = action.getContext();
        int gutter = inset ? dp(context, 5) : 0;
        action.setAllCaps(false);
        title(action);
        action.setTextColor(primary ? Color.WHITE : dark ? 0xffedf2ed : 0xff27332c);
        action.setMinimumHeight(dp(context, inset ? 56 : 48));
        action.setStateListAnimator(null);
        action.setElevation(0);
        GradientDrawable surface = roundedSurface(context, primary ? 0xff4f6655 : dark ? 0xff3a423c : 0xffe3e5e2);
        RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf(primary || dark ? 0x33ffffff : 0x1f27332c),
            surface, null);
        action.setBackground(inset ? new InsetDrawable(ripple, gutter) : ripple);
        labelSpacing(action, inset ? 17 : 12, inset ? 13 : 8);
        if (inset) {
            int textWidth = (int) Math.ceil(android.text.Layout.getDesiredWidth(action.getText(), action.getPaint()));
            action.setMinimumWidth(Math.max(action.getMinimumWidth(),
                textWidth + action.getCompoundPaddingLeft() + action.getCompoundPaddingRight()));
        }
    }

    static void labelSpacing(Button action, int horizontal, int vertical) {
        Context context = action.getContext();
        int sides = dp(context, Math.max(12, horizontal));
        int topBottom = dp(context, vertical);
        action.setSingleLine(true);
        action.setHorizontallyScrolling(false);
        action.setMaxLines(1);
        action.setEllipsize(null);
        action.setPaddingRelative(sides, topBottom, sides, topBottom);
        action.requestLayout();
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
