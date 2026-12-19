package com.eclipe.arcanum.menu;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;
import static com.eclipe.arcanum.menu.GameplayUi.*;

final class RedeemCodeScreen extends Screen {
    private final GameplayScreen owner;
    private final Consumer<List<String>> showReward, equipReward;
    private final long opened = Util.getMillis();
    private long closing, changed;
    private int x, y, w, h;
    private RedeemCodeInput input;
    private GameplayUi.Button submit;
    private RedemptionResult result;
    private boolean processing;

    RedeemCodeScreen(GameplayScreen owner, Consumer<List<String>> showReward, Consumer<List<String>> equipReward) {
        super(text("Redeem Code"));
        this.owner = owner;
        this.showReward = showReward;
        this.equipReward = equipReward;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean isInGameUi() { return true; }
    private boolean success() { return result != null && result.error() == null; }

    @Override protected void init() {
        if (owner.width != width || owner.height != height) owner.resize(width, height);
        w = Math.min(308, width - 16);
        h = success() ? 178 : 146;
        x = (width - w) / 2;
        y = (height - h) / 2;
        int bottom = y + h - 33;
        int half = (w - 40) / 2;
        action(x + w - 24, y + 7, 17, 17, "X", false, this::onClose);
        action(x + 16, bottom, half, 20, success() ? "Close" : "Cancel", false, this::onClose);
        if (success()) {
            action(x + w - 16 - half, bottom, half, 20, "Equip Now", true, () -> {
                equipReward.accept(result.unlocked());
                onClose();
            });
        } else {
            String value = input == null ? "" : input.getValue();
            input = addRenderableWidget(new RedeemCodeInput(font, x + 23, y + 67, w - 46));
            input.setValue(value);
            input.setEditable(!processing);
            input.setResponder(ignored -> result = null);
            setInitialFocus(input);
            submit = action(x + w - 16 - half, bottom, half, 20, "Redeem", true, this::redeem);
            updateSubmit();
        }
    }

    private GameplayUi.Button action(int ax, int ay, int aw, int ah, String label, boolean primary, Runnable run) {
        return addRenderableWidget(new GameplayUi.Button(ax, ay, aw, ah, label, -1, run) {
            @Override protected void renderContents(GuiGraphics g, int mx, int my, float partial) {
                float focus = hover.to(active && isHoveredOrFocused() ? 1 : 0, 130);
                int bg = primary && active ? 0xff8337cf : 0xff21162e;
                surface(g, ax, ay, aw, ah, ARGB.srgbLerp(focus, bg, primary ? 0xffa855f7 : 0xff41295e),
                    primary && active ? 0xffc084fc : 0xff593580);
                centered(g, primary && processing ? "Checking" + ".".repeat((int) (Util.getMillis() / 230 % 4)) : label,
                    ax + aw / 2, ay + (ah - 8) / 2, active ? WHITE : MUTED);
            }
        });
    }

    private void updateSubmit() {
        submit.active = closing == 0 && !input.getValue().isBlank() && !RedeemCodeManager.busy();
    }

    private void redeem() {
        if (success() || processing || closing != 0) return;
        updateSubmit();
        if (!submit.active) return;
        processing = true;
        submit.active = false;
        result = null;
        input.setEditable(false);
        RedeemCodeManager.request(input.getValue(), response -> {
            processing = false;
            if (minecraft.screen != this || closing != 0) return;
            changed = Util.getMillis();
            result = response;
            if (success()) {
                showReward.accept(response.unlocked());
                rebuildWidgets();
            } else {
                input.setEditable(true);
                setFocused(input);
            }
        });
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (closing != 0) return true;
        if (!success() && getFocused() == input && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER)) {
            redeem();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        return closing != 0 || super.mouseClicked(event, twice);
    }

    @Override public void onClose() { if (closing == 0) closing = Util.getMillis(); }
    @Override public void tick() {
        if (closing != 0 && Util.getMillis() - closing >= 110) minecraft.setScreen(owner);
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        if (minecraft.level == null) owner.renderBackground(g, -1, -1, delta);
        else g.fill(0, 0, width, height, 0x770b0910);
        owner.render(g, -1, -1, delta);
        g.nextStratum();
        if (ClientSettings.global().blur) renderBlurredBackground(g);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        long now = Util.getMillis();
        float amount = Math.clamp(closing == 0 ? (now - opened) / 155f : 1 - (now - closing) / 110f, 0, 1);
        float ease = 1 - (1 - amount) * (1 - amount);
        g.fill(0, 0, width, height, MenuArt.opacity(0xff0b0910, .72f * ease));
        g.pose().pushMatrix();
        g.pose().translate(0, (1 - ease) * 12);
        for (int i = 4; i > 0; i--) rounded(g, x - i, y - i, w + 2 * i, h + 2 * i, 0x18361559);
        surface(g, x, y, w, h, 0xff140b20, 0xff593580);
        int center = x + w / 2;
        int titleColor = success() ? 0xff22c55e : WHITE;
        String title = success() ? "Redemption Successful!" : "Redeem Code";
        int left = center - (font.width(text(title)) + 24) / 2;
        RedeemCodeButton.icon(g, success() ? "redeem_success" : "redeem_gift", left, y + 12, 18);
        text(g, title, left + 24, y + 17, w - 58, titleColor);
        if (success()) {
            int count = result.unlocked().size();
            String name = count == 1 ? ParticleRegistry.find(result.unlocked().getFirst()).name() : "Celestial Aura and Shadow Aura";
            centered(g, "You have unlocked " + name + "!", center, y + 36, WHITE);
            for (int i = 0; i < count; i++) {
                var item = ParticleRegistry.find(result.unlocked().get(i));
                int cx = center + (2 * i + 1 - count) * 59;
                rounded(g, cx - 45, y + 48, 90, 62, 0xff211930);
                AuraPreviewRenderer.thumbnail(g, item, cx - 46, y + 48, 92, 62, y, y + h);
                centered(g, item.name(), cx, y + 112, WHITE);
                centered(g, "EXCLUSIVE", cx, y + 125, 0xffc084fc);
            }
            float t = Math.clamp((now - changed) / 1350f, 0, 1);
            if (t < 1) for (int i = 0; i < 28; i++) {
                double a = i * 2.4;
                int px = center + (int) (Math.cos(a) * t * (80 + i * 2));
                int py = y + 77 + (int) (Math.sin(a) * t * 72 + 41 * t * t);
                g.fill(px, py, px + 2, py + 2, MenuArt.opacity(i % 2 == 0 ? WHITE : 0xff22c55e, 1 - t));
            }
        } else {
            String prompt = "Enter a redemption code to unlock exclusive cosmetics!";
            fitted(g, prompt, center - Math.min(w - 24, font.width(text(prompt))) / 2, y + 40, w - 24, MUTED);
            surface(g, x + 16, y + 59, w - 32, 24, BLACK, input.isFocused() ? 0xffa855f7 : 0xff593580);
            updateSubmit();
            if (input.getValue().isEmpty()) text(g, "Enter redemption code...", x + 30, y + 67, w - 54, MUTED);
            if (result != null) centered(g, result.message(), center,
                y + 91 + (int) (3 * Math.max(0, 1 - (now - changed) / 160f)), 0xffef4444);
            if (processing) {
                int px = x + 18 + (int) ((now % 900) / 900f * (w - 63));
                g.fill(px, y + 81, px + 26, y + 83, 0xffc084fc);
            }
        }
        super.render(g, mx, my, delta);
        g.pose().popMatrix();
    }
}
