package com.grox.mod;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.particles.ParticleType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(GroxMod.ID)
public class GroxMod {
    public static final String ID = "grox";

    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);
    private static final DeferredRegister<ParticleType<?>> PARTICLES = DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, ID);

    // Las presas (Grox y los demás jugadores controlados por IA)
    public static final RegistryObject<EntityType<PreyEntity>> PREY = ENTITIES.register("prey",
            () -> EntityType.Builder.<PreyEntity>of(PreyEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.8F).clientTrackingRange(10).noSummon().build("prey"));

    // FroggyDoom y el Froggydude de la IA
    public static final RegistryObject<EntityType<DoomEntity>> DOOM = ENTITIES.register("doom",
            () -> EntityType.Builder.<DoomEntity>of(DoomEntity::new, MobCategory.CREATURE)
                    .sized(0.6F, 1.0F).clientTrackingRange(10).noSummon().build("doom"));

    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, ID);

    // TUN: el golpe de Froggydude
    public static final RegistryObject<SoundEvent> TUN = SOUNDS.register("tun",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(ID, "tun")));

    // Partes del cuerpo de quien muere a manos de Froggydude: se comen con clic derecho
    public static final RegistryObject<EntityType<PartEntity>> PART = ENTITIES.register("part",
            () -> EntityType.Builder.<PartEntity>of(PartEntity::new, MobCategory.MISC)
                    .sized(0.4F, 0.4F).clientTrackingRange(8).updateInterval(3).noSummon().build("part"));

    // Humo gris propio (no es el humo de Minecraft)
    public static final RegistryObject<SimpleParticleType> SMOKE = PARTICLES.register("smoke",
            () -> new SimpleParticleType(false));

    public GroxMod() {
        IEventBus bus = FMLJavaModLoadingContext.get().getModEventBus();
        ENTITIES.register(bus);
        PARTICLES.register(bus);
        SOUNDS.register(bus);
        bus.addListener((EntityAttributeCreationEvent e) -> {
            e.put(PREY.get(), PreyEntity.createAttributes().build());
            e.put(DOOM.get(), DoomEntity.createAttributes().build());
        });
        MinecraftForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> {
            FroggyManager.register(e.getDispatcher());
            GameManager.register(e.getDispatcher());
        });
        MinecraftForge.EVENT_BUS.register(FroggyManager.class);
        MinecraftForge.EVENT_BUS.register(GameManager.class);
        Network.register();
    }
}
