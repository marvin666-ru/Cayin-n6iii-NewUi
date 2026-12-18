package dev.hificontrol.n6launcher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;

import java.util.function.Consumer;

/** Search field and result container for a scoped library search. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class LibrarySearchContent extends LinearLayout {
    final EditText search;
    final LinearLayout results;

    LibrarySearchContent(Context context, Palette palette, String hint, String query,
                         Consumer<String> changed, Runnable submit) {
        super(context);
        setOrientation(VERTICAL);
        search = new EditText(context);
        search.setSingleLine(true);
        search.setTextSize(14);
        search.setTextColor(palette.text);
        search.setHintTextColor(palette.muted);
        search.setHint(hint);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(dp(13), 0, dp(13), 0);
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(palette.panel);
        surface.setCornerRadius(dp(10));
        search.setBackground(surface);
        LayoutParams fieldSize = new LayoutParams(-1, dp(48));
        fieldSize.topMargin = dp(3);
        addView(search, fieldSize);
        search.setText(query);
        search.setSelection(search.length());
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                changed.accept(value.toString());
            }
            @Override public void afterTextChanged(Editable value) { }
        });
        search.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            submit.run();
            return true;
        });
        results = new LinearLayout(context);
        results.setOrientation(VERTICAL);
        addView(results);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
