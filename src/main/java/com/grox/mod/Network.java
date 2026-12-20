package com.grox.mod;

import com.grox.mod.client.FroggyClient;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public class Network {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(GroxMod.ID, "main"), () -> "6", "6"::equals, "6"::equals);

    // Estado de un jugador Froggydude (lengua: -1 nada, -2 al aire, id = atrapó a esa entidad)
    public record FroggySync(int entityId, boolean converted, boolean slamming, int victimId, boolean mouth, int tongue) {}

    public record Blood(int entityId, int level) {}

    // Tecla del cliente: 0 = abrir/cerrar la boca, 1 = lengua, 2 = morder
    public record Input(int action) {}

    public static void register() {
        CHANNEL.messageBuilder(FroggySync.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeVarInt(m.entityId());
                    b.writeBoolean(m.converted());
                    b.writeBoolean(m.slamming());
                    b.writeInt(m.victimId());
                    b.writeBoolean(m.mouth());
                    b.writeInt(m.tongue());
                })
                .decoder(b -> new FroggySync(b.readVarInt(), b.readBoolean(), b.readBoolean(), b.readInt(),
                        b.readBoolean(), b.readInt()))
                .consumerMainThread((m, ctx) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        FroggyClient.onSync(m.entityId(), m.converted(), m.slamming(), m.victimId(), m.mouth(), m.tongue())))
                .add();

        CHANNEL.messageBuilder(Blood.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((m, b) -> {
                    b.writeVarInt(m.entityId());
                    b.writeByte(m.level());
                })
                .decoder(b -> new Blood(b.readVarInt(), b.readByte()))
                .consumerMainThread((m, ctx) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                        FroggyClient.onBlood(m.entityId(), m.level())))
                .add();

        CHANNEL.messageBuilder(Input.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder((m, b) -> b.writeByte(m.action()))
                .decoder(b -> new Input(b.readByte()))
                .consumerMainThread((m, ctx) -> {
                    ServerPlayer sp = ctx.get().getSender();
                    if (sp == null) return;
                    if (m.action() == 0) FroggyManager.toggleMouth(sp);
                    else if (m.action() == 1) FroggyManager.tonguePress(sp);
                    else if (m.action() == 2) FroggyManager.bite(sp);
                })
                .add();
    }

    public static void sendInput(int action) {
        CHANNEL.sendToServer(new Input(action));
    }

    private static FroggySync of(ServerPlayer p) {
        FroggyManager.Slam slam = FroggyManager.SLAMS.get(p.getUUID());
        return new FroggySync(p.getId(), Froggy.converted(p), Froggy.slamming(p),
                slam == null ? -1 : slam.victim().getId(), FroggyManager.mouthOpen(p), FroggyManager.tongueTarget(p));
    }

    // a ti y a quien te rodea
    public static void sendFroggy(ServerPlayer p) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> p), of(p));
    }

    public static void sendFroggyTo(ServerPlayer watcher, ServerPlayer target) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), of(target));
    }

    public static void sendBlood(Entity e, int level) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> e), new Blood(e.getId(), level));
    }

    public static void sendBloodTo(ServerPlayer watcher, Entity e, int level) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> watcher), new Blood(e.getId(), level));
    }
}
