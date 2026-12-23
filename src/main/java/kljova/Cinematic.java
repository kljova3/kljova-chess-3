package kljova;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.phys.Vec3;

/** Kamera doleti mobu u facu. */
public class Cinematic {
    private static Vec3 to, look;
    private static long start;
    private static boolean wild;

    public static void start(int id, boolean dragon) {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level.getEntity(id);
        if (e == null) return;
        look = e instanceof EnderDragon d ? d.head.position().add(0, 0.5, 0) : e.getEyePosition();
        Vec3 dir = mc.player.getEyePosition().subtract(look).multiply(1, 0, 1).normalize();
        to = look.add(dir.scale(dragon ? 6 : 1.4));
        float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        if (e instanceof LivingEntity l && !dragon) {
            l.yHeadRot = l.yHeadRotO = l.yBodyRot = l.yBodyRotO = yaw;
            l.setYRot(yaw);
        }
        start = System.currentTimeMillis();
        wild = dragon;
    }
    public static void stop() { to = null; }
    public static boolean active() { return to != null; }
    public static Vec3 look() { return look; }
    public static Vec3 position(Vec3 from) {
        long ms = System.currentTimeMillis() - start;
        if (!wild) {
            double t = Math.min(1, ms / 900.0);
            return from.lerp(to, t * t * (3 - 2 * t));
        }
        // zmaj: spirala oko glave, pa nagli nalet i tresenje
        if (ms < 2800) {
            double t = ms / 2800.0, angle = t * Math.PI * 4, r = 22 - 12 * t;
            return look.add(Math.cos(angle) * r, 9 * (1 - t) * Math.cos(angle * 1.5), Math.sin(angle) * r);
        }
        double t = Math.min(1, (ms - 2800) / 350.0);
        double shake = Math.max(0, 1 - (ms - 3150) / 1500.0) * 0.5;
        Vec3 wide = look.add(10, 0, 0);
        return wide.lerp(to, t * t).add(Math.sin(ms * 0.09) * shake, Math.cos(ms * 0.13) * shake, Math.sin(ms * 0.11) * shake);
    }
}
