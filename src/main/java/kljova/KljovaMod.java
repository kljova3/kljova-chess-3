package kljova;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import java.util.*;

public class KljovaMod implements ModInitializer {
    public record Challenge(int id, boolean dragon) implements CustomPacketPayload {
        public static final Type<Challenge> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("kljovachess", "challenge"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Challenge> CODEC = StreamCodec.of(
            (b, v) -> { b.writeInt(v.id); b.writeBoolean(v.dragon); }, b -> new Challenge(b.readInt(), b.readBoolean()));
        public Type<Challenge> type() { return TYPE; }
    }
    public record Result(int id, boolean won) implements CustomPacketPayload {
        public static final Type<Result> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("kljovachess", "result"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Result> CODEC = StreamCodec.of(
            (b, v) -> { b.writeInt(v.id); b.writeBoolean(v.won); }, b -> new Result(b.readInt(), b.readBoolean()));
        public Type<Result> type() { return TYPE; }
    }
    static final String FIGHT = "kljova_fight";
    private final Map<UUID, Integer> pending = new HashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>(); // sat: server tickovi

    static boolean peaceful(Entity e) {
        boolean evil = e instanceof Enemy || e instanceof NeutralMob
            && !(e instanceof TamableAnimal t && t.isTame());
        return evil && !e.getTags().contains(FIGHT);
    }
    static void freeze(Mob m) { m.addTag("kljova_frozen"); m.setNoAi(true); }
    static void unfreeze(Mob m) { if (m.removeTag("kljova_frozen")) m.setNoAi(false); }
    private void challengeDragon(ServerPlayer p, EnderDragon d) {
        freeze(d); pending.put(p.getUUID(), d.getId());
        ServerPlayNetworking.send(p, new Challenge(d.getId(), true));
    }
    public void onInitialize() {
        PayloadTypeRegistry.playS2C().register(Challenge.TYPE, Challenge.CODEC);
        PayloadTypeRegistry.playC2S().register(Result.TYPE, Result.CODEC);

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((target, source, amount) -> {
            Entity from = source.getEntity();
            if (target instanceof ServerPlayer && from != null && peaceful(from)) return false;
            if (from instanceof ServerPlayer && peaceful(target)) {
                if (target instanceof EnderDragon d && from instanceof ServerPlayer p) { // udarac zmaja = izazov na sah
                    if (!pending.containsKey(p.getUUID()) && !p.isCreative()) challengeDragon(p, d);
                    return false;
                }
                target.addTag(FIGHT); // udario si ga = odbio si sah
            }
            return true;
        });

        ServerPlayNetworking.registerGlobalReceiver(Result.TYPE, (r, ctx) -> {
            ServerPlayer p = ctx.player();
            if (!Objects.equals(pending.get(p.getUUID()), r.id())) return;
            pending.remove(p.getUUID());
            cooldown.put(p.getUUID(), (long) p.server.getTickCount() + 60);
            Entity e = p.serverLevel().getEntity(r.id());
            if (!(e instanceof Mob m)) return;
            unfreeze(m);
            if (!r.won()) { m.addTag(FIGHT); m.setTarget(p); return; }
            if (m instanceof EnderDragon d) d.kill();
            else m.hurt(p.damageSources().playerAttack(p), 10000f); // ispada loot
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                if (p.isSpectator() || p.isCreative() || !p.isAlive()) { pending.remove(p.getUUID()); continue; }
                ServerLevel level = p.serverLevel();
                Integer cur = pending.get(p.getUUID());
                if (cur != null && level.getEntity(cur) == null) { pending.remove(p.getUUID()); cur = null; }
                for (Mob m : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(16), KljovaMod::peaceful)) {
                    if (m.getTarget() instanceof Player) m.setTarget(null);
                    if (cur == null || cur != m.getId()) unfreeze(m);
                    if (m instanceof Creeper c) c.setSwellDir(-1);
                    if (cur == null && server.getTickCount() >= cooldown.getOrDefault(p.getUUID(), 0L)
                            && !(m instanceof EnderDragon) && m.distanceTo(p) <= 3 && p.hasLineOfSight(m)) {
                        freeze(m); cur = m.getId(); pending.put(p.getUUID(), cur);
                        ServerPlayNetworking.send(p, new Challenge(cur, false));
                    }
                }
                if (cur == null && level.dimension() == Level.END) for (EnderDragon d : level.getDragons()) {
                    unfreeze(d);
                    if (peaceful(d) && d.isAlive() && d.distanceTo(p) < 80) {
                        challengeDragon(p, d);
                        break;
                    }
                }
            }
        });
    }
}
