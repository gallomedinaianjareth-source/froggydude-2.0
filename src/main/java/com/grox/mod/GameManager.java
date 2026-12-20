package com.grox.mod;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

// "Atrapa a los demás": cazar, escapar, pelear contra FroggyDoom y cazar al mono
public class GameManager {
    private static final String[] NAMES = {"Sammy", "shawndaman", "RexMC", "KevincitoMC", "MaxMC",
            "LuisMC", "CarlitosMC", "ManzanitaMC", "FranklinMC", "IancitoMC"};
    // una por cada skin de novia (girl_0 ... girl_9)
    private static final String[] GIRLS = {"Luna", "Valentina", "Camila", "Rosita", "Sofia",
            "Mariana", "Paola", "Noelia", "Victoria", "Fernanda"};
    private static final int DRAGON_TICKS = 20 * 60 * 20;   // 20 minutos si nadie cae
    private static final int ESCAPE_TICKS = 20 * 60 * 5;    // sobrevive 5 minutos
    private static final Random RND = new Random();

    private static final String[] CASUAL = {
            "¿Alguien ha visto a FroggyDudeMC?", "Yo me quedo cerca del grupo.", "Ojalá el dragón caiga pronto.",
            "Tengo hambre, ¿alguien tiene comida?", "No me gusta este silencio...", "¿Seguimos con el plan del dragón?",
            "Mantengan los ojos abiertos.", "Escuché pasos raros por ahí.", "Si lo ven, griten.",
            "¿Cuánto falta para el dragón?"};
    private static final String[] ALERT = {
            "¡FroggyDudeMC viene hacia mí! ¡Ayuda!", "¡Está aquí! ¡Corran!", "¡Lo veo! ¡Viene en cuatro patas!",
            "¡Alerta! ¡FroggyDudeMC está cerca!", "¡Auxilio! ¡Me persigue!"};
    private static final String[] ALERT_REPLY = {
            "¡¿Dónde está?!", "¡Aguanta, ya voy!", "¡Sepárense, no se queden juntos!", "¡Yo me escondo!",
            "¡Corre hacia nosotros, hagámosle frente!"};
    private static final String[][] ARGUE = {
            {"¡Esto es tu culpa, {b}!", "¿Mi culpa? ¡Tú fuiste el que hizo ruido, {a}!", "Dejen de pelear, nos van a encontrar."},
            {"{b}, ¿por qué no ayudas con el dragón?", "Estoy ocupado huyendo, {a}. ¿Y tú?", "Los dos hablan mucho y hacen poco."},
            {"{b}, ¡te dije que no te separaras!", "No me dejaste opción, {a}.", "Cállense, creo que lo oigo."}};
    private static final String[] LOVE_G = {
            "{b}, mi amor, no te separes de mí.", "Mi amor, tengo miedo...", "{b}, mi amor, ¿me cuidas?",
            "Te amo, mi amor.", "Mi amor, ¿estás bien?"};
    private static final String[] LOVE_B = {
            "Tranquila, mi amor, yo te protejo.", "Estoy contigo, mi amor.", "Mi amor, no pasará nada.",
            "Yo también te amo, mi amor.", "Mi amor, quédate cerca de mí."};
    private static final String[] REPLY_ANY = {
            "Aquí andamos, con cuidado.", "No sé, pero no me gusta nada esto.", "Sí, te escucho. Sigue hablando.",
            "Qué raro todo... ¿no crees?", "Yo solo quiero que esto termine.", "Mejor no hagamos ruido."};

    private enum Mode { HUNT, ESCAPE, FIGHT, MONKEY }

    private static Game game;
    private static long gtick;
    private static final List<Task> TASKS = new ArrayList<>();
    private static final Map<UUID, UUID> GIRLFRIENDS = new HashMap<>();   // jugador -> su novia

    private static class Task {
        final long due;
        final Runnable run;
        Task(long due, Runnable run) { this.due = due; this.run = run; }
    }

    private static class Game {
        Mode mode;
        UUID player;
        final Set<UUID> prey = new HashSet<>();
        final Map<UUID, String> names = new HashMap<>();
        UUID boss;
        boolean bossDead;
        int total, caught, nextChat = 400, milestone, endIn = -1, timeLeft;
        float progress;
        ServerBossEvent bar;
        String winTitle = "", winSub = "";
    }

    // ---------- Comandos ----------

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("cazar")
                .then(Commands.literal("jugadores")
                        .then(Commands.argument("cantidad", IntegerArgumentType.integer(1, 10))
                                .executes(c -> startHunt(c.getSource().getPlayerOrException(),
                                        IntegerArgumentType.getInteger(c, "cantidad")))))
                .then(Commands.literal("grox").executes(c -> startHunt(c.getSource().getPlayerOrException(), 1)))
                .then(Commands.literal("terminar").executes(c -> stop(c.getSource().getPlayerOrException()))));

        d.register(Commands.literal("pelear")
                .then(Commands.literal("froggydoom").executes(c -> startFight(c.getSource().getPlayerOrException()))));

        d.register(Commands.literal("escapar")
                .then(Commands.literal("de")
                        .then(Commands.literal("froggydude")
                                .then(Commands.literal("con")
                                        .then(Commands.argument("cantidad", IntegerArgumentType.integer(1, 10))
                                                .executes(c -> startEscape(c.getSource().getPlayerOrException(),
                                                        IntegerArgumentType.getInteger(c, "cantidad"))))))));

        d.register(Commands.literal("monkey")
                .then(Commands.literal("manhunt").executes(c -> startMonkey(c.getSource().getPlayerOrException())))
                .then(Commands.literal("terminar").executes(c -> stop(c.getSource().getPlayerOrException()))));

        d.register(Commands.literal("novia").executes(c -> girlfriend(c.getSource().getPlayerOrException())));
    }

    private static int stop(ServerPlayer p) {
        if (game == null) {
            p.sendSystemMessage(Component.literal("No hay ninguna partida."));
            return 0;
        }
        finish(p.server, false, "§7Partida terminada", "");
        return 1;
    }

    private static boolean busy(ServerPlayer p) {
        if (game != null) {
            p.sendSystemMessage(Component.literal("§cYa hay una partida en marcha. Usa /cazar terminar."));
            return true;
        }
        return false;
    }

    private static Game newGame(Mode mode, ServerPlayer p) {
        game = new Game();
        game.mode = mode;
        game.player = p.getUUID();
        return game;
    }

    private static void makeBar(ServerPlayer p, String name, BossEvent.BossBarColor color) {
        game.bar = new ServerBossEvent(Component.literal(name), color, BossEvent.BossBarOverlay.PROGRESS);
        game.bar.setProgress(0F);
        game.bar.addPlayer(p);
    }

    // /cazar jugadores N: tú eres Froggydude y cazas a N jugadores (el primero es Grox), cada uno con su novia
    private static int startHunt(ServerPlayer p, int count) {
        if (busy(p)) return 0;
        newGame(Mode.HUNT, p);
        FroggyManager.setConverted(p, true);           // ya empiezas en cuatro patas
        spawnCouples(p, count, 16, 36);
        makeBar(p, "Progreso hacia el dragón", BossEvent.BossBarColor.PURPLE);
        FroggyManager.title(p, "§c§l¡A CAZAR!", "§fCómetelos antes de que maten al dragón");
        return 1;
    }

    // /escapar de froggydude con N: huyes de un Froggydude de IA junto a N jugadores (y sus novias)
    private static int startEscape(ServerPlayer p, int count) {
        if (busy(p)) return 0;
        newGame(Mode.ESCAPE, p);
        game.timeLeft = ESCAPE_TICKS;
        spawnCouples(p, count, 5, 10);
        DoomEntity d = spawnDoom(p, 1, "FroggyDudeMC", 200, 0.30, 40);
        game.boss = d.getUUID();
        makeBar(p, "Sobrevive", BossEvent.BossBarColor.GREEN);
        FroggyManager.title(p, "§c§l¡CORRE!", "§fSobrevive 5 minutos o mata a Froggydude");
        return 1;
    }

    // /pelear froggydoom: 500 corazones para los dos
    private static int startFight(ServerPlayer p) {
        if (busy(p)) return 0;
        newGame(Mode.FIGHT, p);
        FroggyManager.setConverted(p, true);
        FroggyManager.fightMode = true;
        setMaxHealth(p, 1000);
        DoomEntity d = spawnDoom(p, 0, "FroggyDoom", 1000, 0.34, 14);
        game.boss = d.getUUID();
        makeBar(p, "FroggyDoom", BossEvent.BossBarColor.RED);
        FroggyManager.title(p, "§4§lFROGGYDOOM", "§fMátalo... él también te matará");
        return 1;
    }

    // /monkey manhunt: un mono en cuatro patas con tus poderes; mátalo y cómete sus partes
    private static int startMonkey(ServerPlayer p) {
        if (busy(p)) return 0;
        newGame(Mode.MONKEY, p);
        FroggyManager.setConverted(p, true);
        DoomEntity d = spawnDoom(p, 2, "Mono", 150, 0.32, 18);
        game.boss = d.getUUID();
        makeBar(p, "Mono", BossEvent.BossBarColor.YELLOW);
        FroggyManager.title(p, "§6§l¡CÓMETE AL MONO!", "§fSi te estrella, golpéalo para escapar");
        return 1;
    }

    // /novia: aparece (o se va) tu novia
    private static int girlfriend(ServerPlayer p) {
        UUID old = GIRLFRIENDS.remove(p.getUUID());
        if (old != null) {
            Entity en = p.serverLevel().getEntity(old);
            if (en != null) {
                en.discard();
                p.sendSystemMessage(Component.literal("§7Terminaste con tu novia."));
                return 1;
            }
        }
        int skin = RND.nextInt(10);
        String name = GIRLS[skin];
        String me = p.getGameProfile().getName();
        PreyEntity g = makePrey(p.serverLevel(), name + " §d❤ §7novia de " + me, name, 10 + skin, 20);
        if (g == null) return 0;
        g.owner = p.getUUID();
        g.loverName = me;
        g.moveTo(p.getX() + 1.5, p.getY(), p.getZ() + 1.5, 0F, 0F);
        p.serverLevel().addFreshEntity(g);
        GIRLFRIENDS.put(p.getUUID(), g.getUUID());
        p.sendSystemMessage(Component.literal("§e<" + name + "> §fHola, mi amor. Ahora soy tu novia. Háblame en el chat."));
        return 1;
    }

    // ---------- Aparecer entidades ----------

    private static PreyEntity makePrey(ServerLevel level, String tag, String base, int skin, float health) {
        PreyEntity e = GroxMod.PREY.get().create(level);
        if (e == null) return null;
        e.setSkin(skin);
        e.baseName = base;
        e.setCustomName(Component.literal(tag));
        e.setCustomNameVisible(true);
        e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        e.setHealth(health);
        return e;
    }

    // N jugadores (el primero es Grox), cada uno con su novia
    private static void spawnCouples(ServerPlayer p, int count, int minR, int maxR) {
        ServerLevel level = p.serverLevel();
        List<String> names = new ArrayList<>(List.of(NAMES));
        Collections.shuffle(names, RND);
        List<Integer> skins = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9));
        Collections.shuffle(skins, RND);
        List<Integer> girls = new ArrayList<>(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8, 9));
        Collections.shuffle(girls, RND);

        for (int i = 0; i < count; i++) {
            String bn = i == 0 ? "GroxMC" : names.get(i - 1);
            int bs = i == 0 ? 0 : skins.get(i - 1);
            int gs = girls.get(i);
            String gn = GIRLS[gs];

            PreyEntity boy = makePrey(level, bn, bn, bs, i == 0 ? 40 : 20);
            PreyEntity girl = makePrey(level, gn + " §d❤ §7novia de " + bn, gn, 10 + gs, 20);
            if (boy == null || girl == null) continue;
            BlockPos pos = findSpot(level, p, minR, maxR);
            boy.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, RND.nextFloat() * 360F, 0F);
            girl.moveTo(pos.getX() + 2.0, pos.getY(), pos.getZ() + 0.5, RND.nextFloat() * 360F, 0F);
            boy.loverName = gn;
            girl.loverName = bn;
            girl.owner = boy.getUUID();
            level.addFreshEntity(boy);
            level.addFreshEntity(girl);
            for (PreyEntity pe : List.of(boy, girl)) {
                game.prey.add(pe.getUUID());
                game.names.put(pe.getUUID(), pe.baseName);
            }
        }
        game.total = game.prey.size();    // 10 jugadores = 20 a los que atrapar
    }

    private static DoomEntity spawnDoom(ServerPlayer p, int variant, String name, float health, double speed, int dist) {
        ServerLevel level = p.serverLevel();
        DoomEntity d = GroxMod.DOOM.get().create(level);
        d.setVariant(variant);
        d.setCustomName(Component.literal(name));
        d.setCustomNameVisible(true);
        d.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        d.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed);
        d.setHealth(health);
        BlockPos pos = findSpot(level, p, dist, dist + 6);
        d.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, RND.nextFloat() * 360F, 0F);
        level.addFreshEntity(d);
        return d;
    }

    private static BlockPos findSpot(ServerLevel level, ServerPlayer p, int minR, int maxR) {
        for (int i = 0; i < 15; i++) {
            double a = RND.nextDouble() * Math.PI * 2, r = minR + RND.nextInt(Math.max(1, maxR - minR));
            int x = (int) (p.getX() + Math.cos(a) * r), z = (int) (p.getZ() + Math.sin(a) * r);
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
            if (level.getBlockState(top.below()).isSolid() && level.getFluidState(top).isEmpty()) return top;
        }
        return p.blockPosition().offset(6, 0, 0);
    }

    private static void setMaxHealth(ServerPlayer p, float v) {
        AttributeInstance a = p.getAttribute(Attributes.MAX_HEALTH);
        if (a != null) a.setBaseValue(v);
        p.setHealth(v);
    }

    // ---------- Ciclo del juego ----------

    public static boolean handlesDeath(LivingEntity dead) {
        return game != null && game.mode == Mode.MONKEY && dead.getUUID().equals(game.boss);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        gtick++;
        for (Iterator<Task> it = new ArrayList<>(TASKS).iterator(); it.hasNext(); ) {
            Task t = it.next();
            if (gtick >= t.due) {
                TASKS.remove(t);
                t.run.run();
            }
        }
        if (game == null) return;
        MinecraftServer server = e.getServer();
        ServerPlayer player = server.getPlayerList().getPlayer(game.player);
        if (player == null) {
            finish(server, false, "", "");
            return;
        }
        if (game.endIn >= 0) {
            if (--game.endIn == 0) finish(server, true, game.winTitle, game.winSub);
            return;
        }
        if (player.isDeadOrDying()) {
            finish(server, false, "§c§lPERDISTE", game.mode == Mode.HUNT ? "§fTe atraparon" : "§fTe mataron");
            return;
        }
        Entity boss = game.boss == null ? null : player.serverLevel().getEntity(game.boss);

        switch (game.mode) {
            case HUNT -> tickHunt(server, player);
            case ESCAPE -> {
                game.timeLeft--;
                if (gtick % 10 == 0) {
                    game.bar.setProgress(Math.max(0F, Math.min(1F, 1F - (float) game.timeLeft / ESCAPE_TICKS)));
                    game.bar.setName(Component.literal("Sobrevive · " + (game.timeLeft / 20) + " s"));
                }
                if (game.timeLeft <= 0) {
                    win("§a§l¡SOBREVIVISTE!", "§fFroggydude no te atrapó", 60);
                    return;
                }
                tickChat(server, boss);
            }
            case FIGHT, MONKEY -> {
                if (boss instanceof LivingEntity le && gtick % 5 == 0) {
                    game.bar.setProgress(Math.max(0F, Math.min(1F, le.getHealth() / le.getMaxHealth())));
                }
                if (game.mode == Mode.MONKEY && game.bossDead && gtick % 20 == 0) {
                    var left = player.serverLevel().getEntities(EntityTypeTest.forClass(PartEntity.class),
                            pe -> pe.quest);
                    game.bar.setName(Component.literal("Pedacitos por comer: " + left.size()));
                    if (left.isEmpty()) win("§a§l¡TE COMISTE AL MONO!", "§fNo quedó nada", 60);
                }
            }
        }
    }

    private static void win(String title, String sub, int delay) {
        game.winTitle = title;
        game.winSub = sub;
        game.endIn = delay;
    }

    private static void tickHunt(MinecraftServer server, ServerPlayer hunter) {
        int remaining = game.prey.size();
        if (remaining == 0) {
            win("§a§l¡GANASTE EL JUEGO!", "§fAtrapaste a todos", 80);
            return;
        }
        // cuantos más queden, más rápido avanzan hacia el dragón
        game.progress += ((float) remaining / game.total) / DRAGON_TICKS;
        if (gtick % 10 == 0) {
            game.bar.setProgress(Math.min(1F, game.progress));
            game.bar.setName(Component.literal("Progreso hacia el dragón · quedan " + remaining));
        }
        if (game.progress >= 1F) {
            finish(server, false, "§c§lPERDISTE", "§fCazaron al dragón");
            return;
        }
        int pct = (int) (game.progress * 100);
        if (pct >= 25 * (game.milestone + 1) && game.milestone < 3) {
            game.milestone++;
            say(server, randomPrey(null), "Vamos por el " + pct + "% con el dragón, ¡apúrense!");
        }
        tickChat(server, hunter);
    }

    // conversaciones entre las IA y alertas cuando el perseguidor se acerca
    private static void tickChat(MinecraftServer server, Entity threat) {
        if (game.prey.isEmpty()) return;
        if (--game.nextChat <= 0) {
            game.nextChat = 300 + RND.nextInt(400);
            randomChat(server);
        }
        if (gtick % 20 == 0 && threat != null) alerts(server, threat);
    }

    private static List<PreyEntity> alive(ServerLevel level) {
        List<PreyEntity> out = new ArrayList<>();
        for (UUID id : game.prey) if (level.getEntity(id) instanceof PreyEntity pe) out.add(pe);
        return out;
    }

    private static void alerts(MinecraftServer server, Entity threat) {
        for (PreyEntity prey : alive((ServerLevel) threat.level())) {
            if (prey.alertCooldown > 0) {
                prey.alertCooldown -= 20;
                continue;
            }
            if (prey.distanceToSqr(threat) < 20 * 20) {
                prey.alertCooldown = 600;
                String name = game.names.get(prey.getUUID());
                say(server, name, pick(ALERT));
                String other = randomPrey(name);
                if (other != null) later(60, () -> say(server, other, pick(ALERT_REPLY)));
            }
        }
    }

    private static void randomChat(MinecraftServer server) {
        ServerLevel level = server.overworld();
        float r = RND.nextFloat();
        // parejas: siempre se dicen "mi amor"
        if (r < 0.3F) {
            for (PreyEntity pe : alive(level)) {
                if (pe.isGirl() && pe.owner != null && game.prey.contains(pe.owner)) {
                    String g = game.names.get(pe.getUUID()), b = pe.loverName;
                    say(server, g, pick(LOVE_G).replace("{b}", b));
                    later(60, () -> say(server, b, pick(LOVE_B)));
                    return;
                }
            }
        }
        String a = randomPrey(null);
        String b = randomPrey(a);
        if (b == null || r < 0.6F) {
            say(server, a, pick(CASUAL));
        } else if (r < 0.85F) {
            String[] fight = ARGUE[RND.nextInt(ARGUE.length)];
            say(server, a, fill(fight[0], a, b));
            later(50, () -> say(server, b, fill(fight[1], a, b)));
            later(110, () -> say(server, RND.nextBoolean() ? a : b, fill(fight[2], a, b)));
        } else {
            say(server, a, b + ", ¿ya viste a FroggyDudeMC?");
            later(50, () -> say(server, b, "No, pero escuché algo corriendo en cuatro patas."));
        }
    }

    private static String fill(String s, String a, String b) { return s.replace("{a}", a).replace("{b}", b); }

    private static String pick(String[] arr) { return arr[RND.nextInt(arr.length)]; }

    private static void later(int ticks, Runnable r) { TASKS.add(new Task(gtick + ticks, r)); }

    private static String randomPrey(String except) {
        List<String> n = new ArrayList<>();
        if (game != null) for (UUID id : game.prey) {
            String nm = game.names.get(id);
            if (nm != null && !nm.equals(except)) n.add(nm);
        }
        return n.isEmpty() ? (except == null ? "GroxMC" : null) : n.get(RND.nextInt(n.size()));
    }

    private static void say(MinecraftServer server, String name, String text) {
        server.getPlayerList().broadcastSystemMessage(Component.literal("§f<§e" + name + "§f> " + text), false);
    }

    // ---------- Hablar con las IA ----------

    // Escribes en el chat y la IA más cercana (o la que nombraste) te contesta, aunque seas el cazador
    @SubscribeEvent
    public static void onChat(ServerChatEvent e) {
        ServerPlayer sp = e.getPlayer();
        String msg = e.getRawText().toLowerCase(Locale.ROOT);
        List<PreyEntity> near = sp.serverLevel().getEntitiesOfClass(PreyEntity.class, sp.getBoundingBox().inflate(48));
        if (near.isEmpty()) return;
        near.sort((a, b) -> Double.compare(a.distanceToSqr(sp), b.distanceToSqr(sp)));
        PreyEntity who = near.get(0);
        for (PreyEntity pe : near) {
            if (!pe.baseName.isEmpty() && msg.contains(pe.baseName.toLowerCase(Locale.ROOT))) {
                who = pe;
                break;
            }
        }
        final PreyEntity w = who;
        final String reply = replyTo(w, sp, msg);
        final String name = w.baseName.isEmpty() ? w.getName().getString() : w.baseName;
        final MinecraftServer server = sp.server;
        server.execute(() -> later(25 + RND.nextInt(30), () -> say(server, name, reply)));
    }

    private static String replyTo(PreyEntity pe, ServerPlayer sp, String msg) {
        boolean mine = pe.owner != null && pe.owner.equals(sp.getUUID());
        String name = pe.baseName.isEmpty() ? "yo" : pe.baseName;
        if (has(msg, "hola", "buenas", "hey", "ola")) {
            return mine ? "Hola, mi amor. ¿Estás bien?" : "¡Hola! Cuidado, FroggyDudeMC anda cerca.";
        }
        if (has(msg, "te amo", "te quiero", "novia", "novio", "amor")) {
            if (mine) return "Yo también te amo, mi amor.";
            if (pe.isGirl()) return "Lo siento, yo soy novia de " + pe.loverName + ". ¿Verdad, mi amor?";
            return "Mi novia es " + pe.loverName + ". ¡Y la voy a proteger!";
        }
        if (has(msg, "quien eres", "quién eres", "tu nombre", "como te llamas", "cómo te llamas")) {
            return "Soy " + name + (pe.loverName.isEmpty() ? "." : (pe.isGirl() ? ", novia de " : ", novio de ") + pe.loverName + ".");
        }
        if (has(msg, "donde", "dónde", "ayuda", "auxilio", "corre", "huye")) {
            return mine ? "¡Aquí estoy, mi amor! ¡No me sueltes!" : "¡Estoy cerca! ¡No te quedes quieto!";
        }
        if (has(msg, "froggy", "froggydude", "monstruo", "mono")) {
            return "Ni me lo menciones... me da escalofríos.";
        }
        if (mine) return "Te escucho, mi amor. " + REPLY_ANY[RND.nextInt(REPLY_ANY.length)];
        return REPLY_ANY[RND.nextInt(REPLY_ANY.length)];
    }

    private static boolean has(String msg, String... words) {
        for (String w : words) if (msg.contains(w)) return true;
        return false;
    }

    // ---------- Muertes ----------

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent e) {
        if (game == null || e.getEntity().level().isClientSide) return;
        MinecraftServer server = e.getEntity().getServer();
        LivingEntity dead = e.getEntity();

        if (dead instanceof EnderDragon && game.mode == Mode.HUNT) {
            finish(server, false, "§c§lPERDISTE", "§fCazaron al dragón");
            return;
        }
        if (dead.getUUID().equals(game.boss)) {
            game.bossDead = true;
            ServerPlayer p = server.getPlayerList().getPlayer(game.player);
            switch (game.mode) {
                case MONKEY -> {
                    PartEntity.dismember(dead, true);
                    if (p != null) p.displayClientMessage(Component.literal("§6Cómete todos sus pedacitos (clic derecho)"), true);
                    game.bar.setName(Component.literal("Pedacitos por comer: " + PartEntity.PIECES));
                }
                case FIGHT -> win("§a§l¡GANASTE!", "§fFroggyDoom cayó", 80);
                case ESCAPE -> win("§a§l¡GANASTE!", "§fFroggydude cayó", 80);
                default -> { }
            }
            return;
        }
        if (dead instanceof PreyEntity prey && game.prey.remove(prey.getUUID())) {
            String name = game.names.get(prey.getUUID());
            if (e.getSource().getEntity() instanceof ServerPlayer sp && sp.getUUID().equals(game.player)) game.caught++;
            // su pareja reacciona
            String lover = prey.loverName;
            if (lover != null && !lover.isEmpty() && game.names.containsValue(lover)) {
                later(25, () -> say(server, lover, "¡NOOO! ¡" + name + ", mi amor!"));
            }
            if (!game.prey.isEmpty()) {
                String other = randomPrey(lover);
                if (other != null) {
                    later(60, () -> say(server, other, "¡" + name + " cayó! Quedamos " + game.prey.size() + ". ¡Corran!"));
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            resetHealth(p);
            p.sendSystemMessage(Component.literal("§e[Atrapa a los demás] §f/cazar jugadores 1-10 · /cazar grox · /escapar de froggydude con 1-10"
                    + " · /pelear froggydoom · /monkey manhunt · /novia"));
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) {
            resetHealth(p);
            p.setHealth(p.getMaxHealth());
        }
    }

    // 500 corazones siempre: pelees con FroggyDoom, con el mono o con nadie
    private static void resetHealth(ServerPlayer p) {
        AttributeInstance a = p.getAttribute(Attributes.MAX_HEALTH);
        if (a != null && a.getBaseValue() != 1000) {
            a.setBaseValue(1000);
            p.setHealth(1000F);
        }
    }

    private static void finish(MinecraftServer server, boolean won, String title, String subtitle) {
        Game g = game;
        game = null;
        if (g == null) return;
        FroggyManager.fightMode = false;
        if (g.bar != null) g.bar.removeAllPlayers();
        for (ServerLevel level : server.getAllLevels()) {
            for (UUID id : g.prey) {
                Entity en = level.getEntity(id);
                if (en != null) en.discard();
            }
            if (g.boss != null) {
                Entity en = level.getEntity(g.boss);
                if (en != null) en.discard();
            }
            for (PartEntity pe : level.getEntities(EntityTypeTest.forClass(PartEntity.class), pe -> pe.quest)) pe.discard();
        }
        ServerPlayer p = server.getPlayerList().getPlayer(g.player);
        if (p != null) {
            if (g.mode != Mode.ESCAPE) FroggyManager.setConverted(p, false);
            FroggyManager.clearBlood(p);
            if (!title.isEmpty()) FroggyManager.title(p, title, subtitle);
        }
        FroggyManager.clearAllBlood();
    }
}
