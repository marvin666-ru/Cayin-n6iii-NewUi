package dev.hificontrol.n6launcher;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;
import java.util.function.Consumer;

/** Parametric EQ graph and band controls; dialogs and navigation remain in MainActivity. */
// Built programmatically with required screen state/actions; never inflated from XML.
@android.annotation.SuppressLint("ViewConstructor")
final class PeqSettingsContent extends LinearLayout {
    interface Actions {
        void graphChanged(int index, JSONObject changed, boolean moved);
        void selectBand(int index);
        void chooseFilter(JSONObject data, JSONObject band, PeqGraphView graph);
        void error(String message);
    }

    final int selectedBand;
    private final JSONObject data;
    private final Actions actions;
    private final SettingsUi ui;
    private final Palette palette;
    private PeqGraphView graph;

    PeqSettingsContent(Context context, Palette palette, JSONObject data, int selectedBand,
                       Actions actions) {
        super(context);
        setOrientation(VERTICAL);
        this.palette = palette;
        this.data = data;
        this.actions = actions;
        this.ui = new SettingsUi(context, palette, this);
        JSONArray bands = data.optJSONArray("bands");
        this.selectedBand = bands == null || bands.length() == 0 ? 0
                : Math.max(0, Math.min(bands.length() - 1, selectedBand));
        addEnableSwitch();
        addGraph();
        addPreamp();
        if (bands == null || bands.length() == 0) return;
        JSONObject band = bands.optJSONObject(this.selectedBand);
        if (band == null) return;
        addSelector(bands.length());
        addBandControls(band);
    }

    private void addEnableSwitch() {
        LinearLayout panel = ui.devicePanel();
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(row);
        TextView title = ui.addText(row, UiText.get(R.string.hifi_enable_peq_f62b01), 15, palette.text, true, 0, 0);
        title.setLayoutParams(new LayoutParams(0, -2, 1));
        Switch enabled = new Switch(getContext());
        enabled.setChecked(CayinPeq.enabled(getContext()));
        enabled.setContentDescription(UiText.get(R.string.hifi_enable_peq_f62b01));
        row.addView(enabled);
        enabled.setOnCheckedChangeListener((button, checked) -> {
            try { CayinPeq.setEnabled(getContext(), data, checked); }
            catch (Exception e) {
                actions.error(UiText.get(R.string.hifi_could_not_switch_peq_699bf9));
                button.setChecked(!checked);
            }
        });
    }

    private void addGraph() {
        LinearLayout panel = ui.devicePanel();
        ui.addText(panel, UiText.get(R.string.hifi_calculated_response_30_hz_20_khz_78c3ff), 10, palette.muted, true, 0, 3);
        graph = new PeqGraphView(getContext(), data, palette, selectedBand,
                (index, changed, moved) -> actions.graphChanged(index, changed, moved));
        panel.addView(graph, new LayoutParams(-1, dp(185)));
        ui.addText(panel, UiText.get(R.string.hifi_drag_a_point_frequency_horizontally_gain_vertically_14bce0),
                10, palette.muted, false, 4, 0);
    }

    private void addPreamp() {
        LinearLayout panel = ui.devicePanel();
        TextView label = ui.devicePanelTitle(panel,
                String.format(Locale.ROOT, UiText.get(R.string.hifi_preamp_1f_db_26ebf2), data.optDouble("preamp", 0)));
        SeekBar bar = slider(UiText.get(R.string.hifi_preamp_337970), 140,
                Math.max(0, Math.min(140, (int) Math.round((data.optDouble("preamp", 0) + 12) * 10))),
                value -> label.setText(String.format(Locale.ROOT, UiText.get(R.string.hifi_preamp_1f_db_26ebf2), (value - 120) / 10.0)),
                value -> {
                    try {
                        data.put("preamp", (value - 120) / 10.0);
                        CayinPeq.savePreamp(getContext(), data);
                        graph.invalidate();
                    } catch (Exception e) { actions.error(UiText.get(R.string.hifi_could_not_save_preamp_5bba25)); }
                });
        panel.addView(bar, new LayoutParams(-1, dp(36)));
    }

    private void addSelector(int count) {
        LinearLayout panel = ui.devicePanel();
        ui.devicePanelTitle(panel, UiText.get(R.string.hifi_bands_7dc115));
        for (int start = 0; start < count; start += 5) {
            LinearLayout buttons = new LinearLayout(getContext());
            buttons.setOrientation(HORIZONTAL);
            panel.addView(buttons, new LayoutParams(-1, dp(48)));
            for (int i = start; i < Math.min(start + 5, count); i++) {
                int index = i;
                boolean selected = index == selectedBand;
                TextView button = new TextView(getContext());
                button.setText(String.valueOf(index + 1));
                button.setTextSize(14);
                button.setTypeface(null, android.graphics.Typeface.BOLD);
                button.setTextColor(selected ? palette.accent : palette.text);
                button.setGravity(Gravity.CENTER);
                button.setContentDescription(UiText.get(R.string.hifi_band_78ed8a) + (index + 1));
                button.setSelected(selected);
                button.setFocusable(true);
                if (selected) button.setBackground(PlaybackDeck.selectedKey(palette, dp(8)));
                buttons.addView(button, new LayoutParams(0, -1, 1));
                button.setOnClickListener(v -> {
                    if (selectedBand != index) actions.selectBand(index);
                });
            }
        }
    }

    private void addBandControls(JSONObject band) {
        LinearLayout panel = ui.devicePanel();
        Switch enabled = new Switch(getContext());
        enabled.setText(UiText.get(R.string.hifi_band_enabled_f6a993));
        enabled.setTextColor(palette.text);
        enabled.setChecked(band.optInt("enable", 0) == 1);
        panel.addView(enabled);
        enabled.setOnCheckedChangeListener((button, checked) -> saveBand(band, "enable", checked ? 1 : 0));

        TextView frequencyLabel = ui.devicePanelTitle(panel,
                UiText.format(R.string.hifi_frequency_8d30a2, band.optInt("freq", 1000), UiText.get(R.string.hifi_hz_b35779)));
        SeekBar frequency = slider(UiText.get(R.string.hifi_frequency_913df4), 1000,
                (int) Math.round(1000 * Math.log(band.optDouble("freq", 1000) / 30) / Math.log(20000.0 / 30)),
                value -> frequencyLabel.setText(UiText.format(R.string.hifi_frequency_8d30a2, Math.round(30 * Math.pow(20000.0 / 30, value / 1000.0)), UiText.get(R.string.hifi_hz_b35779))),
                value -> saveBand(band, "freq", Math.round(30 * Math.pow(20000.0 / 30, value / 1000.0))));
        panel.addView(frequency, new LayoutParams(-1, dp(36)));

        TextView gainLabel = ui.devicePanelTitle(panel,
                String.format(Locale.ROOT, UiText.get(R.string.hifi_gain_1f_db_30c676), band.optDouble("gain", 0)));
        SeekBar gain = slider(UiText.get(R.string.hifi_gain_ef9389), 180,
                (int) Math.round((band.optDouble("gain", 0) + 9) * 10),
                value -> gainLabel.setText(String.format(Locale.ROOT, UiText.get(R.string.hifi_gain_1f_db_30c676), (value - 90) / 10.0)),
                value -> saveBand(band, "gain", (value - 90) / 10.0));
        panel.addView(gain, new LayoutParams(-1, dp(36)));

        TextView qLabel = ui.devicePanelTitle(panel,
                String.format(Locale.ROOT, "Q · %.2f", band.optDouble("q", 0.2)));
        SeekBar q = slider("Q", 1000,
                (int) Math.round(1000 * Math.log(band.optDouble("q", 0.2) / 0.2) / Math.log(100)),
                value -> qLabel.setText(String.format(Locale.ROOT, "Q · %.2f", 0.2 * Math.pow(100, value / 1000.0))),
                value -> saveBand(band, "q", Math.round(0.2 * Math.pow(100, value / 1000.0) * 100) / 100.0));
        panel.addView(q, new LayoutParams(-1, dp(36)));
        int filter = band.optInt("filter", 1);
        String filterName = filter == 0 ? "Low Shelf" : filter == 2 ? "High Shelf" : "Peaking";
        ui.deviceRow(this, UiText.get(R.string.hifi_filter_type_5f6151), filterName, null, null,
                () -> actions.chooseFilter(data, band, graph), true);
    }

    private SeekBar slider(String label, int max, int progress,
                           Consumer<Integer> onProgress, Consumer<Integer> onStop) {
        SeekBar bar = new SeekBar(getContext());
        bar.setMax(max);
        bar.setProgress(progress);
        bar.setContentDescription(label);
        ColorStateList accent = ColorStateList.valueOf(palette.accent);
        bar.setProgressTintList(accent);
        bar.setThumbTintList(accent);
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(palette.line));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar view, int value, boolean fromUser) {
                if (fromUser) onProgress.accept(value);
            }
            @Override public void onStartTrackingTouch(SeekBar view) { }
            @Override public void onStopTrackingTouch(SeekBar view) { onStop.accept(view.getProgress()); }
        });
        return bar;
    }

    private void saveBand(JSONObject band, String key, Object value) {
        try {
            band.put(key, value);
            CayinPeq.saveBand(getContext(), data, selectedBand);
            graph.invalidate();
        } catch (Exception e) { actions.error(UiText.get(R.string.hifi_could_not_save_peq_parameter_bb97d9)); }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + .5f);
    }
}
