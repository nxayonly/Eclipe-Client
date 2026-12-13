package com.eclipe.arcanum.menu;

import com.google.gson.JsonPrimitive;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class SettingsControls {
    static final class Slider extends AbstractSliderButton {
        private final String label;
        private final double min;
        private final double max;
        private final DoubleConsumer change;

        Slider(int x, int y, int width, String label, double current, double min, double max, DoubleConsumer change) {
            super(x, y, width, 17, Component.literal(label), (current - min) / (max - min));
            this.label = label;
            this.min = min;
            this.max = max;
            this.change = change;
            updateMessage();
        }

        @Override
        protected void updateMessage() {
            setMessage(GameplayUi.text(label + "  " + String.format(java.util.Locale.ROOT, "%.2f", amount())));
        }

        private double amount() { return min + value * (max - min); }

        @Override
        protected void applyValue() { change.accept(amount()); }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int x = getX(), y = getY(), w = getWidth();
            GameplayUi.frame(graphics, x, y, w, 17, GameplayUi.CARD, isHoveredOrFocused() ? GameplayUi.accent() : GameplayUi.BORDER);
            int fill = (int) Math.round((w - 4) * value);
            graphics.fill(x + 2, y + 13, x + w - 2, y + 15, GameplayUi.OFF);
            graphics.fill(x + 2, y + 13, x + 2 + fill, y + 15, GameplayUi.accent());
            GameplayUi.text(graphics, getMessage().getString(), x + 4, y + 2, w - 8, GameplayUi.WHITE);
        }
    }

    static final class Choice extends GameplayScreen {
        private final List<String> choices;
        private final String selected;
        private final Consumer<String> set;
        private int page, count, x, y, rows;

        Choice(Screen parent, String label, List<String> choices, String selected, Consumer<String> set) {
            super(parent, label);
            this.choices = choices;
            this.selected = selected;
            this.set = set;
        }

        @Override
        protected void init() {
            rows = Math.max(1, (height - 70) / 21);
            int pages = Math.max(1, (choices.size() + rows - 1) / rows);
            page = Math.clamp(page, 0, pages - 1);
            int start = page * rows;
            count = Math.min(rows, choices.size() - start);
            x = width / 2 - 75;
            y = height / 2 - (count * 21 + 21) / 2;
            for (int row = 0; row < count; row++) {
                String choice = choices.get(start + row);
                button(x, y + row * 21, 150, 18, (choice.equals(selected) ? "✓ " : "") + choice, -1, () -> {
                    set.accept(choice);
                    onClose();
                });
            }
            int bottom = y + count * 21;
            button(x + 30, bottom, 90, 18, "Back", -1, this::onClose);
            if (pages > 1) {
                button(x, bottom, 25, 18, "<", -1, () -> { page--; rebuildWidgets(); }).active = page > 0;
                button(x + 125, bottom, 25, 18, ">", -1, () -> { page++; rebuildWidgets(); }).active = page < pages - 1;
            }
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            GameplayUi.frame(graphics, width / 2 - 83, y - 23, 166, count * 21 + 49, GameplayUi.PANEL, GameplayUi.BORDER);
            GameplayUi.centered(graphics, getTitle().getString(), width / 2, y - 16, GameplayUi.WHITE);
            super.render(graphics, mouseX, mouseY, delta);
            transition(graphics);
        }
    }

    static final class ColorPicker extends GameplayScreen {
        private final Consumer<String> accept;
        private String value;
        private EditBox input;

        ColorPicker(Screen parent, String label, String initial, Consumer<String> accept) {
            super(parent, label);
            value = initial;
            this.accept = accept;
        }

        @Override
        protected void init() {
            int x = width / 2 - 80;
            int y = height / 2 - 54;
            input = addRenderableWidget(new EditBox(font, x, y, 160, 17, Component.literal("Hex color")));
            input.setMaxLength(7);
            input.setValue(value);
            input.setResponder(text -> { if (text.matches("#[a-fA-F0-9]{6}")) value = text; });
            String[] samples = {"#FFFFFF", "#A855F7", "#C084FC", "#63DBF1", "#FFE18A", "#FF738B", "#151019"};
            for (int index = 0; index < samples.length; index++) {
                String sample = samples[index];
                addRenderableWidget(new GameplayUi.Button(x + index * 23, y + 23, 20, 17, sample, -1, () -> input.setValue(sample)) {
                    @Override
                    protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
                        GameplayUi.frame(graphics, getX(), getY(), getWidth(), getHeight(), ClientSettings.parseColor(sample),
                            isHoveredOrFocused() || sample.equalsIgnoreCase(value) ? GameplayUi.WHITE : GameplayUi.BORDER);
                    }
                });
            }
            int rgb = ClientSettings.parseColor(value);
            for (int index = 0; index < 3; index++) {
                int shift = (2 - index) * 8;
                addRenderableWidget(new Slider(x, y + 46 + index * 20, 160, List.of("Red", "Green", "Blue").get(index),
                    rgb >> shift & 255, 0, 255, amount -> {
                        int color = ClientSettings.parseColor(value) & ~(255 << shift);
                        color |= (int) Math.round(amount) << shift;
                        input.setValue(String.format(java.util.Locale.ROOT, "#%06X", color & 0xffffff));
                    }));
            }
            button(x, y + 108, 77, 17, "Cancel", -1, this::onClose);
            button(x + 83, y + 108, 77, 17, "Apply", -1, () -> {
                accept.accept(value);
                onClose();
            });
        }

        @Override
        public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int x = width / 2 - 89;
            int y = height / 2 - 74;
            GameplayUi.frame(graphics, x, y, 178, 155, GameplayUi.PANEL, GameplayUi.BORDER);
            GameplayUi.centered(graphics, getTitle().getString(), width / 2, y + 7, ClientSettings.parseColor(value));
            super.render(graphics, mouseX, mouseY, delta);
            transition(graphics);
        }
    }

    static JsonPrimitive numericInput(String text, ClientSettings.Control control, JsonPrimitive previous) {
        if (text.isBlank() || text.equals("-")) return previous;
        try {
            return control.validate(new JsonPrimitive(Integer.parseInt(text)));
        } catch (NumberFormatException ignored) {
            return previous;
        }
    }

    private SettingsControls() { }
}
