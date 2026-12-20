package com.grox.mod;

import net.minecraft.world.entity.player.Player;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// Estado de Froggydude. En el servidor vive en los datos del jugador; en el cliente, en estos conjuntos.
public class Froggy {
    public static final Set<Integer> C_CONVERTED = ConcurrentHashMap.newKeySet();
    public static final Set<Integer> C_SLAMMING = ConcurrentHashMap.newKeySet();
    public static final Set<Integer> C_MOUTH = ConcurrentHashMap.newKeySet();
    public static final Set<Integer> C_AIR = ConcurrentHashMap.newKeySet();
    public static final Set<Integer> C_CLIMB = ConcurrentHashMap.newKeySet();
    // froggy -> a quién está estrellando
    public static final Map<Integer, Integer> C_VICTIM = new ConcurrentHashMap<>();
    // froggy -> a quién le lanzó la lengua (-2 = al aire)
    public static final Map<Integer, Integer> C_TONGUE = new ConcurrentHashMap<>();
    // entidad -> nivel de heridas (0-3)
    public static final Map<Integer, Integer> C_BLOOD = new ConcurrentHashMap<>();

    public static boolean isVictim(int id) { return C_VICTIM.containsValue(id); }

    public static boolean converted(Player p) {
        if (p.level() == null) return false;
        return p.level().isClientSide ? C_CONVERTED.contains(p.getId()) : p.getPersistentData().getBoolean("Froggy");
    }

    public static boolean slamming(Player p) {
        if (p.level() == null) return false;
        return p.level().isClientSide ? C_SLAMMING.contains(p.getId()) : FroggyManager.SLAMS.containsKey(p.getUUID());
    }
}
