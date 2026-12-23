package kljova;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import java.util.*;

public class ChessScreen extends Screen {
    private final int id; private final boolean dragon;
    private Chess game; private String puzzle;
    private final boolean full; // cela partija umesto zagonetke
    private final int elo;
    private int hearts = 1, selected = -1, wait, lastFrom = -1, lastTo = -1;
    private boolean started;
    private String msg = "";
    private int timeLeft, ending;
    private boolean endWon;
    private long introStart = System.currentTimeMillis(), animStart;
    private int animFrom = -1, animTo = -1;
    private int preFrom = -1, preTo = -1, preDelay, introTicks;
    private boolean mated, buttons;
    private int arrowFrom = -1;
    private final Set<List<Integer>> arrows = new LinkedHashSet<>();

    public ChessScreen(int id, boolean dragon) {
        super(Component.literal("IZAZOV NA SAH"));
        this.id = id; this.dragon = dragon;
        var e = net.minecraft.client.Minecraft.getInstance().level.getEntity(id);
        elo = dragon ? 1200 : e instanceof net.minecraft.world.entity.monster.Blaze ? 200
            : e instanceof net.minecraft.world.entity.monster.EnderMan ? 400 : 0;
        full = elo > 0;
        puzzle = Chess.PUZZLES[new Random().nextInt(Chess.PUZZLES.length)];
        game = full ? Chess.start() : Chess.fen(puzzle);
    }
    private int sq() { return Math.max(14, Math.min((height - 70) / 8, (width - 20) / 8)); }
    private int left() { return width / 2 - sq() * 4; }
    private int top() { return 40; }

    @Override protected void init() {
        if (started) return;
        if (introTicks == 0) { introStart = System.currentTimeMillis(); Cinematic.start(id, dragon); Effects.sound(id, dragon); }
        buttons = false;
        if (!dragon) addButtons();
    }
    private void addButtons() {
        buttons = true;
        addRenderableWidget(Button.builder(Component.literal("Prihvatam"), b -> {
            started = true; clearWidgets(); Cinematic.stop(); timeLeft = dragon ? 12000 : full ? 6000 : 300; sound(SoundEvents.ENDER_DRAGON_GROWL);
            msg = full ? "Ti si beli. Matiraj ga!" : (game.white ? "Beli" : "Crni") + " na potezu: mat u 1";
        }).bounds(width / 2 - 105, height - 40, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Odbijam! Tuca!"), b -> finish(false))
            .bounds(width / 2 + 5, height - 40, 100, 20).build());
    }
    @Override public boolean isPauseScreen() { return started; } // svet zivi dok traje ulaz
    private void sound(SoundEvent s) { minecraft.getSoundManager().play(SimpleSoundInstance.forUI(s, 1f)); }
    @Override public void removed() { Cinematic.stop(); }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float d) {
        if (started) super.renderBackground(g, mx, my, d);
    }
    private void own(String name) {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvent.createVariableRangeEvent(
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("kljovachess", name)), 1f));
    }
    /** Odigra potez uz animaciju i zvuk. */
    private void play(Chess.Move m) {
        boolean capture = game.b[m.to()] != '.';
        char t = Character.toLowerCase(game.b[m.from()]);
        game.make(m);
        animFrom = lastFrom = m.from(); animTo = lastTo = m.to(); animStart = System.currentTimeMillis();
        if (t == 'r' || t == 'b' || t == 'q') own("slide");
        if (capture) own("capture"); else if (t != 'r' && t != 'b' && t != 'q') own("move");
    }
    private void finish(boolean won) {
        ClientPlayNetworking.send(new KljovaMod.Result(id, won));
        sound(won ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.WITHER_SPAWN);
        minecraft.setScreen(won && dragon ? new CreditsScreen() : null);
    }
    @Override public void tick() {
        if (!started) {
            Effects.particles(id, dragon, ++introTicks);
            if (dragon && !buttons && introTicks >= 80) addButtons();
            return;
        }
        if (ending > 0) { if (--ending == 0) finish(endWon); return; }
        if (--timeLeft <= 0) { finish(false); return; }
        if (timeLeft <= 100 && timeLeft % 20 == 0) own("tick");
        if (wait > 0 && --wait == 0) {
            play(game.bot(elo));
            if (game.mate()) { msg = "MAT! Pogledaj tablu..."; mated = true; preFrom = preTo = selected = -1; endWon = false; ending = 60; }
            else if (game.draw()) { game = Chess.start(); lastFrom = lastTo = animTo = -1; msg = "Remi! Nova partija."; preFrom = preTo = -1; }
            else { preDelay = 7; msg = "Tvoj potez"; }
        }
        if (preDelay > 0 && --preDelay == 0 && preFrom >= 0) {
            int f = preFrom, to = preTo; preFrom = preTo = -1;
            for (Chess.Move m : game.moves())
                if (m.from() == f && m.to() == to && (m.promo() == ' ' || m.promo() == 'q')) { move(m); break; }
        }
    }
    @Override public boolean mouseClicked(double mx, double my, int button) {
        if (!started || ending > 0) return super.mouseClicked(mx, my, button);
        if (button == 1) { arrowFrom = square(mx, my); return true; }
        arrows.clear();
        int c = (int) Math.floor((mx - left()) / sq()), r = (int) Math.floor((my - top()) / sq());
        if (c < 0 || c > 7 || r < 0 || r > 7) return false;
        int s = r * 8 + c;
        if (wait > 0) { // premove dok zmaj razmislja
            if (Chess.own(game.b[s], full || game.white)) { selected = s; preFrom = preTo = -1; }
            else if (selected >= 0) { preFrom = selected; preTo = s; selected = -1; own("tick"); }
            return true;
        }
        if (selected >= 0) for (Chess.Move m : game.moves())
            if (m.from() == selected && m.to() == s && (m.promo() == ' ' || m.promo() == 'q')) { move(m); return true; }
        selected = Chess.own(game.b[s], full || game.white) ? s : -1;
        return true;
    }
    private void move(Chess.Move m) {
        selected = preFrom = preTo = -1; preDelay = 0; play(m);
        if (game.mate()) { msg = "MAT!"; endWon = true; ending = 20; }
        else if (!full) { msg = "Nije mat!"; endWon = false; ending = 30; }
        else if (game.draw()) { game = Chess.start(); lastFrom = lastTo = animTo = -1; msg = "Remi! Nova partija."; }
        else { wait = 20; msg = "Protivnik razmislja... (premove)"; }
    }
    private int square(double mx, double my) {
        int c = (int) Math.floor((mx - left()) / sq()), r = (int) Math.floor((my - top()) / sq());
        return c < 0 || c > 7 || r < 0 || r > 7 ? -1 : r * 8 + c;
    }
    @Override public boolean mouseReleased(double mx, double my, int button) {
        if (button != 1 || arrowFrom < 0) return super.mouseReleased(mx, my, button);
        int to = square(mx, my);
        if (to == arrowFrom) { preFrom = preTo = selected = -1; arrows.clear(); } // obican desni klik brise
        else if (to >= 0) {
            List<Integer> a = List.of(arrowFrom, to);
            if (!arrows.remove(a)) arrows.add(a); // ista strelica ponovo = obrisi
        }
        arrowFrom = -1;
        return true;
    }
    private void arrow(GuiGraphics g, int from, int to) {
        int s = sq(), half = Math.max(2, s / 10), head = Math.max(6, s / 2);
        float x1 = left() + (from % 8 + 0.5f) * s, y1 = top() + (from / 8 + 0.5f) * s;
        float dx = left() + (to % 8 + 0.5f) * s - x1, dy = top() + (to / 8 + 0.5f) * s - y1;
        int len = Math.round((float) Math.sqrt(dx * dx + dy * dy));
        g.pose().pushPose();
        g.pose().translate(x1, y1, 200); // iznad figura
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotation((float) Math.atan2(dy, dx)));
        g.fill(s / 4, -half, len - head, half, 0xCCFFAA00);
        for (int i = 0; i < head; i++) { // vrh strelice
            int w = Math.max(1, (head - i) * 2 / 3);
            g.fill(len - head + i, -w, len - head + i + 1, w, 0xCCFFAA00);
        }
        g.pose().popPose();
    }
    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        if (!started) Effects.overlay(g, width, height, dragon, System.currentTimeMillis() - introStart);
        g.drawCenteredString(font, full ? (dragon ? "ENDER ZMAJ" : elo == 200 ? "BLAZE" : "ENDERMAN") + "  (ELO " + elo + ")" : "IZAZOV NA SAH", width / 2, 8, dragon ? 0xFFD45CFF : 0xFFFFD700);
        if (!started) {
            g.drawCenteredString(font, dragon ? "\"Da vidimo koliko vredis, igracu.\"" : full ? "\"Partija! Ili se bori!\"" : "\"Resi zagonetku... ili se bori!\"", width / 2, height - 56, 0xFFFFFFFF);
            return;
        }
        int sec = (timeLeft + 19) / 20;
        String clock = String.format("%d:%02d", sec / 60, sec % 60);
        g.drawCenteredString(font, "\u2764".repeat(hearts) + "  " + msg + "   " + clock, width / 2, 24, timeLeft <= 100 ? 0xFFFF3333 : 0xFFFFFFFF);
        int s = sq(), x0 = left(), y0 = top();
        g.fill(x0 - 3, y0 - 3, x0 + s * 8 + 3, y0 + s * 8 + 3, 0xFF302E2B);
        List<Chess.Move> legal = selected >= 0 ? game.moves() : List.of();
        for (int i = 0; i < 64; i++) {
            int x = x0 + i % 8 * s, y = y0 + i / 8 * s;
            boolean light = (i / 8 + i % 8) % 2 == 0;
            g.fill(x, y, x + s, y + s, light ? 0xFFEBECD0 : 0xFF739552);
            if (i == lastFrom || i == lastTo || i == selected) g.fill(x, y, x + s, y + s, 0x80F5F649);
            if (i == preFrom || i == preTo) g.fill(x, y, x + s, y + s, 0xB0E04040);
            if (mated) { // kralj pod matom i figure koje ga napadaju
                if (game.b[i] == 'K') g.fill(x, y, x + s, y + s, 0xD0FF2020);
                if (i == lastTo) g.fill(x, y, x + s, y + s, 0xC0FF8800);
            }
        }
        float t = Math.min(1f, (System.currentTimeMillis() - animStart) / 280f);
        for (int i = 0; i < 64; i++) {
            if (game.b[i] == '.' || i == animTo && t < 1) continue;
            piece(g, game.b[i], x0 + i % 8 * s, y0 + i / 8 * s, s);
        }
        if (animTo >= 0 && t < 1) {
            float e = t * t * (3 - 2 * t);
            piece(g, game.b[animTo], Math.round(x0 + (animFrom % 8 + (animTo % 8 - animFrom % 8) * e) * s),
                Math.round(y0 + (animFrom / 8 + (animTo / 8 - animFrom / 8) * e) * s), s);
        }
        for (Chess.Move m : legal) if (m.from() == selected) {
            int x = x0 + m.to() % 8 * s + s / 2, y = y0 + m.to() / 8 * s + s / 2;
            g.fill(x - 3, y - 3, x + 3, y + 3, 0x66000000);
        }
        for (List<Integer> a : arrows) arrow(g, a.get(0), a.get(1));
    }
    private void piece(GuiGraphics g, char p, int x, int y, int s) {
        String name = (Character.isUpperCase(p) ? "w" : "b") + Character.toLowerCase(p);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.blit(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("kljovachess", "textures/piece/" + name + ".png"),
            x, y, s, s, 0f, 0f, 64, 64, 64, 64);
    }
    @Override public boolean shouldCloseOnEsc() { return false; }
}
