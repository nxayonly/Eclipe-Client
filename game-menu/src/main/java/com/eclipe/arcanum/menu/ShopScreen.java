package com.eclipe.arcanum.menu;

import static com.eclipe.arcanum.menu.GameplayUi.*;
import com.eclipe.arcanum.menu.WardrobeCatalog.Extra;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.ARGB;
import net.minecraft.util.Util;

final class ShopScreen extends GameplayScreen {
    private static final int GOLD = 0xffffd36b, LILAC = 0xffd1a7ff, MINT = 0xff84e9c2;
    private static final int[] ICONS = {-1, 4, 3, 6, 2, 5, 0};
    private String category = "All";
    private List<Extra> offers;
    private Extra selected;
    private int page, pages, perPage, revision;
    private int x, y, w, h, gridX, gridY, gridW, gridH, side, sideW, bottom;
    private String status = "";
    private boolean error;
    private PlayerPreview preview;
    private Extra previewed;

    ShopScreen(Screen parent) { super(parent, "Eclipe Shop"); }

    @Override protected void init() {
        CosmeticOwnershipManager.refresh();
        revision = CosmeticOwnershipManager.version();
        offers = ShopCatalog.offers(category);
        if (selected == null || !offers.contains(selected)) selected = offers.getFirst();
        w = Math.min(786, width - 16);
        h = Math.min(462, height - 16);
        x = (width - w) / 2;
        y = (height - h) / 2;
        bottom = y + h - 9;
        sideW = Math.clamp(w * 30 / 100, 101, 235);
        side = x + w - sideW - 9;
        gridX = x + 9;
        gridW = side - gridX - 8;
        gridY = y + 62;
        gridH = bottom - gridY - 22;
        button(x + 9, y + 9, 41, 19, "< Back", -1, this::onClose);
        button(x + w - 58, y + 9, 49, 19, "Refresh", -1, this::refresh);
        addRenderableWidget(new RedeemCodeButton(x + w - 150, y + 9, this::redeem));
        int n = ShopCatalog.CATEGORIES.size();
        int span = w - 18 - 3 * (n - 1);
        for (int i = 0; i < n; i++) {
            String name = ShopCatalog.CATEGORIES.get(i);
            int tabW = (i + 1) * span / n - i * span / n;
            int tabX = x + 9 + i * 3 + i * span / n;
            int icon = tabW > 74 ? ICONS[i] : -1;
            addRenderableWidget(new GameplayUi.Button(tabX, y + 35, tabW, 20, name, icon, () -> {
                if (!category.equals(name)) {
                    category = name;
                    page = 0;
                    selected = null;
                    status = "";
                    rebuildWidgets();
                }
            }) {
                @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
                    boolean activeTab = category.equals(name);
                    float t = hover.to(isHoveredOrFocused() ? 1 : 0, 130);
                    int fill = activeTab ? 0xff45206a : ARGB.srgbLerp(t, 0xff1a1326, 0xff322046);
                    rounded(g, getX(), getY(), getWidth(), 20, fill);
                    int img = icon >= 0 ? 13 : 0;
                    int tx = getX() + (getWidth() - Math.min(getWidth()-4, font.width(text(name)) + img)) / 2;
                    if (icon >= 0) MenuArt.icon(g, icon, tx, getY() + 4, 11, WHITE);
                    fit(g, name, tx + img, getY() + 6, getWidth() - img - 4, activeTab ? WHITE : 0xffcfc3df);
                    if (activeTab) g.fill(getX()+3, getY()+18, getX()+getWidth()-3, getY()+20, LILAC);
                }
            });
        }

        int cols = Math.min(offers.size(), gridW >= 336 && offers.size() != 4 ? 3 : gridW >= 166 ? 2 : 1);
        int rows = Math.min((offers.size()+cols-1)/cols, Math.clamp(gridH / 92, 1, 3));
        perPage = cols * rows;
        pages = (offers.size()+perPage-1)/perPage;
        page = offers.indexOf(selected) / perPage;
        int pageStart = page * perPage;
        int gap = 5;
        for (int i = 0; i < perPage && i + pageStart < offers.size(); i++) {
            int c = i % cols, r = i / cols;
            int dx = c * (gridW + gap) / cols, dy = r * (gridH + gap) / rows;
            int cw = (c+1) * (gridW + gap) / cols - dx - gap;
            int ch = (r+1) * (gridH + gap) / rows - dy - gap;
            addRenderableWidget(new Product(offers.get(pageStart + i), gridX+dx, gridY+dy, cw, ch));
        }
        if (pages > 1) {
            button(gridX+gridW-65, bottom-17, 18, 17, "<", -1, () -> turnPage(-1));
            button(gridX+gridW-18, bottom-17, 18, 17, ">", -1, () -> turnPage(1));
        }
        boolean rear = selected.slot().equals("Capes") || selected.slot().equals("Wings");
        int controls = bottom - 43;
        PlayerPreview next = new PlayerPreview(side+4, gridY+18, sideW-8, controls-gridY-20, rear ? 0 : 180);
        next.tryOn(selected);
        if (preview != null && selected.equals(previewed)) next.copyView(preview);
        previewed = selected;
        preview = addRenderableWidget(next);
        int half = (sideW - 15) / 2;
        button(side + 6, controls, half, 15, "Turn", -1, () -> preview.face(preview.targetYaw() + 180));
        button(side + 9 + half, controls, half, 15, preview.spinning() ? "Stop" : "Spin", -1, () -> {
            preview.spin();
            rebuildWidgets();
        });
        var item = selected.item();
        String action = action(selected);
        boolean locked = CosmeticUnlockRegistry.locked(item.id());
        int bg = locked && !CosmeticUnlockRegistry.exclusive(item.id()) ? 0xff854d0f : 0xff722bb0;
        addRenderableWidget(new GameplayUi.Button(side+6, bottom-23, sideW-12, 18, action, -1, this::act) {
            @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
                float focus = hover.to(isHoveredOrFocused() ? 1 : 0, 130);
                surface(g, getX(), getY(), getWidth(), 18, ARGB.srgbLerp(focus * .19f, bg, WHITE),
                    ARGB.srgbLerp(.52f + .3f * focus, bg, WHITE));
                label(g, action, getX()+getWidth()/2, getY()+5, getWidth()-6, WHITE);
            }
        });
    }

    private String action(Extra offer) {
        String id = offer.item().id();
        if (!CosmeticUnlockRegistry.locked(id)) return equipped(offer) ? "Unequip" : "Equip";
        if (CosmeticUnlockRegistry.exclusive(id)) return "Redeem Code";
        int price = CosmeticOwnershipManager.price(id);
        return price > 0 ? "Buy for " + price + " Coins" : "Refresh prices";
    }

    private boolean equipped(Extra offer) {
        return offer.item().id().equals(MenuPreferences.get().equipment(offer.slot()));
    }

    private void select(Extra offer) {
        selected = offer;
        status = "";
        rebuildWidgets();
    }

    private void turnPage(int by) { select(offers.get(Math.floorMod(page+by, pages) * perPage)); }

    @Override public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (preview.isMouseOver(mx, my)) { preview.zoom((float)dy * .08f); return true; }
        if (pages > 1 && mx >= gridX && mx < gridX+gridW && dy != 0) {
            turnPage(dy > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mx,my,dx,dy);
    }

    @Override public void tick() {
        super.tick();
        if (revision != CosmeticOwnershipManager.version()) rebuildWidgets();
    }

    private void message(String value, boolean failed) {
        status = value;
        error = failed;
    }

    private void refresh() {
        if (RedeemCodeManager.busy()) { message("Please wait...", false); return; }
        message("Refreshing...", false);
        RedeemCodeManager.request(null, r -> message(r.error() == null ? "Shop updated" : r.message(), r.error() != null));
    }

    private void redeem() {
        minecraft.setScreen(new RedeemCodeScreen(this, ids -> {
            category = "Particles";
            String id = ids.contains(selected.item().id()) ? selected.item().id() : ids.getFirst();
            select(ShopCatalog.offers(category).stream().filter(o -> o.item().id().equals(id)).findFirst().orElseThrow());
            message(selected.item().label() + " unlocked", false);
        }, ids -> equip(selected, true)));
    }

    private void equip(Extra offer, boolean wear) {
        boolean saved = MenuPreferences.get().equip(offer.slot(), wear ? offer.item().id() : "");
        message(saved ? offer.item().label() + (wear ? " equipped" : " unequipped") : "Could not save equipment", !saved);
        rebuildWidgets();
    }

    private void act() {
        Extra offer = selected;
        String id = offer.item().id(), title = offer.item().label();
        if (!CosmeticUnlockRegistry.locked(id)) { equip(offer, !equipped(offer)); return; }
        if (CosmeticUnlockRegistry.exclusive(id)) { redeem(); return; }
        if (RedeemCodeManager.busy()) { message("Please wait...", false); return; }
        int price = CosmeticOwnershipManager.price(id);
        if (price <= 0) { refresh(); return; }
        String account = CosmeticOwnershipManager.account();
        minecraft.setScreen(new ConfirmScreen(confirmed -> {
            minecraft.setScreen(this);
            if (!confirmed || !account.equals(CosmeticOwnershipManager.account())) return;
            message("Buying " + title + "...", false);
            RedeemCodeManager.buy(id, price, r -> {
                if (r.error() != null) message(r.message(), true);
                else message(title + " added to Cosmetics", false);
            });
        }, text("Buy " + title + "?"), text("Spend " + price + " Coins to unlock " + title + " for "
            + minecraft.getUser().getName() + "?"), text("Buy"), text("Cancel")));
    }

    @Override public void renderBackground(GuiGraphics g, int mx, int my, float dt) {
        if (minecraft.level == null) MenuArt.background(g, width, height, MenuPreferences.get().options.originalBackdrop);
        else super.renderBackground(g, mx, my, dt);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float dt) {
        surface(g, x, y, w, h, 0xf20e0a17, 0xff513268);
        g.fillGradient(x+2, y+1, x+w-2, y+34, 0xff27163d, 0xff110c1c);
        int coinX = x+w-156;
        String money = CosmeticOwnershipManager.balanceLabel();
        int wallet = Math.min(w-256, font.width(text(money)) + 26);
        int tx = x+59;
        if (w > 420) {
            RedeemCodeButton.icon(g, "redeem_gift", tx, y+10, 15);
            tx += 20;
        }
        String heading = w > 400 ? "Eclipe Shop" : "Shop";
        g.pose().pushMatrix();
        float size = w >= 470 ? 1.4f : 1;
        g.pose().translate(tx, y+(size > 1 ? 12 : 14)).scale(size);
        g.drawString(font, text(heading), 0, 0, WHITE, false);
        g.pose().popMatrix();
        surface(g, coinX-wallet, y+9, wallet, 19, 0xff281d18, 0xff715029);
        if (wallet > 57) {
            rounded(g, coinX-wallet+5, y+13, 11, 11, 0xffce8025);
            rounded(g, coinX-wallet+6, y+13, 9, 9, GOLD);
            g.fill(coinX-wallet+9,y+15,coinX-wallet+12,y+20,0xffd58b22);
            fit(g, money, coinX-wallet+20, y+15, wallet-23, GOLD);
        } else label(g, money, coinX-wallet/2, y+15, wallet-4, GOLD);

        int tint = tint(selected);
        surface(g, side, gridY, sideW, bottom-gridY, 0xff151021, 0xff53356d);
        g.fillGradient(side+2, gridY+2, side+sideW-2, bottom-48, MenuArt.opacity(tint,.19f), 0x00161023);
        int glow = Math.min(sideW, bottom-gridY-50);
        MenuArt.rim(g, side+(sideW-glow)/2, gridY+(bottom-gridY-glow-32)/2, glow, glow, .36f);
        label(g, selected.item().label(), side + sideW/2, gridY+7, sideW-12, WHITE);
        String info = status.isEmpty() ? "Select a cosmetic to try it on" : status;
        fit(g, info, gridX+1, bottom-12, gridW-(pages>1 ? 70 : 2), status.isEmpty() ? MUTED : error ? 0xffff8787 : MINT);
        if (pages>1) centered(g, (page+1) + "/" + pages, gridX+gridW-33, bottom-12, MUTED);
        super.render(g,mx,my,dt);
        transition(g);
    }

    private int tint(Extra offer) {
        String id = offer.item().id();
        if (CosmeticUnlockRegistry.BLACK.equals(id)) return 0xffaa72ff;
        if (CosmeticUnlockRegistry.WHITE.equals(id)) return 0xffc4baff;
        return offer.item().color();
    }

    private void label(GuiGraphics g, String value, int cx, int y, int width, int color) {
        int tw = Math.min(width, font.width(text(value)));
        fit(g, value, cx-tw/2, y, tw, color);
    }

    private void fit(GuiGraphics g, String value, int x, int y, int width, int color) {
        float scale = Math.min(1, width / (float)Math.max(1, font.width(text(value))));
        if (scale <= 0) return;
        g.pose().pushMatrix();
        g.pose().translate(x, y + (1-scale)*4).scale(scale);
        g.drawString(font,text(value),0,0,color,false);
        g.pose().popMatrix();
    }

    private final class Product extends GameplayUi.Button {
        final Extra offer;
        final ParticleCosmetic particle;
        Product(Extra offer, int x, int y, int w, int h) {
            super(x,y,w,h,offer.item().label(),-1,() -> select(offer));
            this.offer = offer;
            particle = ParticleRegistry.find(offer.item().id());
        }

        @Override protected void renderContents(GuiGraphics g, int mx, int my, float dt) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight(), cx = x+w/2;
            boolean chosen = selected.equals(offer);
            float focus = hover.to(isHoveredOrFocused() ? 1 : 0, 140);
            int tint = tint(offer);
            surface(g,x,y,w,h,ARGB.srgbLerp(chosen ? .13f : .04f * focus,0xff181221,tint),
                ARGB.srgbLerp(chosen ? .92f : .13f + .42f * focus,0xff33263f,tint));
            int artH = h - 33, cy = y+3+artH/2;
            g.fillGradient(x+3,y+3,x+w-3,y+artH+3,ARGB.srgbLerp(.21f + .08f * focus,0xff0f0b1c,tint),0xff130e20);
            int art = Math.min(artH-3, w-8);
            MenuArt.rim(g,cx-art/2,cy-art/2,art,art,chosen ? .64f : .35f);
            if (CosmeticUnlockRegistry.exclusive(particle)) {
                AuraPreviewRenderer.thumbnail(g,particle,x+3,y+4,w-6,artH-2,y+3,y+artH+3);
            } else if (particle != null) {
                var config = MenuPreferences.get().particleSettings(particle);
                float scale = Math.min(artH/2.6f, (w-10)/3.3f);
                g.enableScissor(x+3,y+3,x+w-3,y+artH+3);
                double time = MenuPreferences.get().motion() ? Util.getMillis()/1000d : 0;
                ParticlePreviewRenderer.draw(g, ParticleEmitter.sample(particle,config,time,22,null), cx,
                    y+artH+1-Math.round(scale*.32f),scale,config.glow,ParticlePreviewRenderer.Layer.ALL);
                g.disableScissor();
            } else {
                int icon = Math.min(150,Math.round(art * (.81f + .075f * focus)));
                if (offer.slot().equals("Wings")) icon = Math.min(w-8,Math.round(icon * 1.55f));
                ShopCatalog.icon(g,offer.item(),cx,cy,icon);
            }
            if (chosen) {
                g.fill(x+1,y,x+14,y+2,tint);
                g.fill(x,y+1,x+2,y+14,tint);
                g.fill(x+w-14,y+h-2,x+w-1,y+h,tint);
            }
            String id = offer.item().id();
            boolean locked = CosmeticUnlockRegistry.locked(id), code = CosmeticUnlockRegistry.exclusive(id);
            String price = CosmeticOwnershipManager.price(id) > 0 ? CosmeticOwnershipManager.price(id) + " Coins" : "Refresh";
            String tag = !locked ? (equipped(offer) ? "Equipped" : "Owned") : code ? "Code only" : price;
            label(g,offer.item().label(),cx,y+h-25,w-10,WHITE);
            label(g,tag,cx,y+h-13,w-10,!locked ? MINT : code ? LILAC : GOLD);
        }
    }
}
