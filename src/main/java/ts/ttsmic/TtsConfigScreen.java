package ts.ttsmic;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;

/** In-game settings screen: enable toggle, utterance frequency, TTS rate, speak-now, live health. */
public final class TtsConfigScreen extends Screen {
    private static final int WIDTH = 220;
    private static final int ROW = 26;

    private final Screen parent;
    private Config cfg;
    private Button enableButton;
    private IntSlider minSlider;
    private IntSlider maxSlider;
    private IntSlider rateSlider;

    public TtsConfigScreen(Screen parent) {
        super(Component.translatable("ttsmic.gui.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        Keys.markDisplaySafe();
        this.cfg = Config.get();
        TtsMicMod.info("settings screen opened (" + this.width + "x" + this.height + ")");

        int x = this.width / 2 - WIDTH / 2;
        int y = 40;

        this.enableButton = addRenderableWidget(Button.builder(enableLabel(), b -> {
            cfg.enabled = !cfg.enabled;
            cfg.save();
            TtsBridge.setEnabled(cfg.enabled);
            b.setMessage(enableLabel());
            TtsMicMod.info("toggled " + (cfg.enabled ? "ON" : "OFF") + " from GUI");
        }).bounds(x, y, WIDTH, 20).build());

        y += ROW;
        this.minSlider = addRenderableWidget(new IntSlider(x, y, WIDTH, 20, "ttsmic.gui.min_interval",
                Config.MIN_INTERVAL_FLOOR, Config.MAX_INTERVAL_CEIL, cfg.minIntervalSeconds, v -> {
            cfg.minIntervalSeconds = v;
            if (cfg.maxIntervalSeconds < v + 10) {
                cfg.maxIntervalSeconds = Math.min(Config.MAX_INTERVAL_CEIL, v + 10);
                if (maxSlider != null) {
                    maxSlider.sync(cfg.maxIntervalSeconds);
                }
            }
        }));

        y += ROW;
        this.maxSlider = addRenderableWidget(new IntSlider(x, y, WIDTH, 20, "ttsmic.gui.max_interval",
                Config.MIN_INTERVAL_FLOOR, Config.MAX_INTERVAL_CEIL, cfg.maxIntervalSeconds, v -> {
            int clamped = Math.max(v, cfg.minIntervalSeconds + 10);
            if (clamped != v) {
                if (maxSlider != null) {
                    maxSlider.sync(clamped);
                }
            }
            cfg.maxIntervalSeconds = clamped;
        }));

        y += ROW;
        this.rateSlider = addRenderableWidget(new IntSlider(x, y, WIDTH, 20, "ttsmic.gui.rate",
                -10, 10, cfg.sapiRate, v -> cfg.sapiRate = v));

        y += ROW + 4;
        addRenderableWidget(Button.builder(Component.translatable("ttsmic.gui.speak_now"), b -> {
            TtsEngine engine = TtsEngine.get();
            if (engine != null) {
                engine.requestSpeakNow();
                TtsMicMod.info("speak-now requested from GUI");
            }
        }).bounds(x, y, WIDTH, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                .bounds(x, this.height - 28, WIDTH, 20).build());
    }

    private Component enableLabel() {
        boolean on = cfg != null && cfg.enabled;
        return Component.translatable("ttsmic.gui.enabled")
                .append(Component.literal(": "))
                .append(Component.translatable(on ? "ttsmic.gui.on" : "ttsmic.gui.off"));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        drawCentered(graphics, Component.translatable("ttsmic.gui.title").getString(), 16, 0xFFFFFFFF);

        int base = this.height - 118;
        TtsEngine engine = TtsEngine.get();
        if (engine != null) {
            String state = cfg != null && cfg.enabled ? tr("ttsmic.gui.on") : tr("ttsmic.gui.off");
            drawCentered(graphics, tr("ttsmic.gui.status") + ": " + state
                    + " | queued=" + engine.pendingFrames() + " | said=" + engine.utterances(), base, 0xFFA0A0A0);
            long next = engine.secondsUntilNext();
            drawCentered(graphics, tr("ttsmic.gui.next") + ": " + (next < 0 ? "-" : next + "s"), base + 12, 0xFFA0A0A0);
            String last = engine.lastLine();
            if (last.length() > 54) {
                last = last.substring(0, 51) + "...";
            }
            drawCentered(graphics, tr("ttsmic.gui.last") + ": " + last, base + 24, 0xFF808080);
        } else {
            drawCentered(graphics, tr("ttsmic.gui.engine_off"), base, 0xFFFF6060);
        }

        boolean svcUp = VoiceHealth.connected();
        boolean svcTalking = svcUp && VoiceHealth.talking();
        int svcColor = svcTalking ? 0xFF66DD88 : (svcUp ? 0xFFA0A0A0 : 0xFFDD6666);
        drawCentered(graphics, VoiceHealth.describe(), base + 38, svcColor);
        drawCentered(graphics, "Open: " + Keys.openKeyName() + "    Toggle: " + Keys.toggleKeyName(),
                base + 52, 0xFF808080);
        drawCentered(graphics, tr("ttsmic.gui.hint"), base + 64, 0xFF707070);
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    private void drawCentered(GuiGraphicsExtractor graphics, String text, int y, int color) {
        int w = this.font.width(text);
        graphics.text(this.font, text, (this.width - w) / 2, y, color);
    }

    @Override
    public void onClose() {
        if (cfg != null) {
            cfg.save();
        }
        Minecraft.getInstance().setScreen(this.parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Slider over an integer range; writes through to the config on every change. */
    private static final class IntSlider extends AbstractSliderButton {
        private final int min;
        private final int max;
        private final String labelKey;
        private final IntConsumer sink;
        private boolean ready;

        IntSlider(int x, int y, int w, int h, String labelKey, int min, int max, int value, IntConsumer sink) {
            super(x, y, w, h, Component.empty(),
                    max == min ? 0.0D : (clamp(value, min, max) - min) / (double) (max - min));
            this.min = min;
            this.max = max;
            this.labelKey = labelKey;
            this.sink = sink;
            this.ready = true;
            updateMessage();
        }

        private static int clamp(int v, int lo, int hi) {
            return Math.max(lo, Math.min(hi, v));
        }

        int current() {
            return (int) Math.round(this.min + this.value * (this.max - this.min));
        }

        void sync(int v) {
            this.value = this.max == this.min
                    ? 0.0D
                    : (clamp(v, this.min, this.max) - this.min) / (double) (this.max - this.min);
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            if (!this.ready) {
                return;
            }
            setMessage(Component.translatable(this.labelKey, current()));
        }

        @Override
        protected void applyValue() {
            if (!this.ready) {
                return;
            }
            this.sink.accept(current());
            updateMessage();
        }
    }
}
