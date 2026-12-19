package com.eclipe.arcanum.menu;

import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;

final class RedeemCodeInput extends EditBox {
    RedeemCodeInput(Font font, int x, int y, int w) {
        super(font, x, y, w, 12, GameplayUi.text("Redemption code"));
        setBordered(false);
        setTextShadow(false);
        setMaxLength(64);
        setTextColor(0xffffffff);
    }

    static String normalize(String raw) {
        return raw.replaceAll("(?U)\\s+", "").toUpperCase(Locale.ROOT);
    }

    @Override public void insertText(String raw) { super.insertText(normalize(raw)); }
}
