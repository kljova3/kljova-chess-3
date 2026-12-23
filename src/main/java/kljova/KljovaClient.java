package kljova;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class KljovaClient implements ClientModInitializer {
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(KljovaMod.Challenge.TYPE, (c, ctx) ->
            ctx.client().execute(() -> ctx.client().setScreen(new ChessScreen(c.id(), c.dragon()))));
    }
}
