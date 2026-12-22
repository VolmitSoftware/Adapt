package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.gameplay.FixtureVersion;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.gameplay.Fixtures;
import art.arcane.adapt.gameplay.GolemancyDemoFixtures;
import art.arcane.adapt.gameplay.demo.sets.StructureDiscoverySets.StructureApproach;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Ghast;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.LargeFireball;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

public final class DemoStudio implements Listener {
    /** count-blocks reads at most this many blocks. */
    private static final int MAX_COUNT_VOLUME = 200_000;
    private static final String TEAM = "adaptdemo";

    private final Plugin plugin;
    private final Set<UUID> sparringIds = new HashSet<>();
    private final WalkIns walkIns;
    private IncomingShot incomingShot;
    private UUID bowActor;
    private ArrowTrail lastTrail;
    private long arrowSpeed = -1L;
    private UUID impactTarget;
    private int hits;
    private double originalDamage;
    private double modifiedDamage;
    private double finalDamage;
    private String impactCause;
    // Shots can temporarily change base attributes, including speed for a slow dodge demonstration.
    // Preserve this player's original bases so a failed or interrupted take cannot contaminate later shots.
    private static final List<Attribute> SCENE_ATTRIBUTES = List.of(Attribute.MOVEMENT_SPEED, Attribute.KNOCKBACK_RESISTANCE,
            Attribute.EXPLOSION_KNOCKBACK_RESISTANCE, Attribute.ATTACK_SPEED, Attribute.BLOCK_BREAK_SPEED,
            Attribute.BLOCK_INTERACTION_RANGE, Attribute.FALL_DAMAGE_MULTIPLIER, Attribute.LUCK, Attribute.MAX_HEALTH, Attribute.SCALE);
    private final Map<UUID, Map<Attribute, Double>> actorBases = new HashMap<>();
    /** The active site's world; origin is its anchor, or the set's viewpoint once a set is built. */
    private World world;
    private int originX;
    private int originY;
    private int originZ;
    private DemoSet current;
    private final SiteStage siteStage;
    private SiteBuild siteBuild;
    private SiteAudit siteAudit;
    private boolean restartAudit;

    public DemoStudio(Plugin plugin) {
        this.plugin = plugin;
        this.walkIns = new WalkIns(plugin);
        this.siteStage = new SiteStage(plugin);
    }

    /** Loads the site catalog and the template manifest; a bad catalog only disables the site routes. */
    public void enableSites() {
        siteStage.enable(DemoSets.names());
        if (!siteStage.sites().valid()) {
            plugin.getLogger().warning("Demo sites invalid, site routes disabled: " + siteStage.sites().problems());
        }
    }

    /** {@code demo site <id>}. */
    public String site(String id) {
        SiteStage.Activation activation = activateSite(id);
        return "ADAPT_QA DEMO SITE " + activation.site().id() + " {\"site\":\"" + activation.site().id() + "\",\"switched\":"
                + activation.switched() + ",\"first\":" + activation.first() + ",\"origin\":" + originJson() + ",\"digest\":\""
                + activation.digest() + "\",\"restored\":" + activation.restored() + ",\"journal\":" + activation.journal() + ",\"baseline\":"
                + activation.baseline() + ",\"newChunks\":" + siteStage.newChunks() + "}";
    }

    /**
     * {@code demo set <name> <site> [view=<viewpoint>] [key=<entry key>]}: the set is built at its viewpoint (the request,
     * else the site file's assignment, else the entry or set hash) and the reply origin is that viewpoint's anchor.
     */
    public String set(String name, String siteId, String viewpointId, String entryKey) {
        DemoSet next = DemoSets.get(name);
        DemoSite site = siteStage.resolve(siteId, false);
        boolean open = siteStage.sites().openSet(name);
        if (!site.hosts(name) && !open && !DemoSites.FLAT_ID.equals(site.id())) {
            throw new IllegalStateException("set " + name + " is not hosted by site " + site.id());
        }
        DemoSite.Assignment assignment = viewpointId != null ? new DemoSite.Assignment(site.viewpoint(viewpointId), "request")
                : site.assignment(name, entryKey, open);
        World siteWorld = siteStage.world(site);
        BoundingBox volume = SiteSnapshot.bounds(SiteSnapshot.absoluteVolume(site, siteWorld));
        GolemancyDemoFixtures.Cleared cleared = GolemancyDemoFixtures.clearDemoState(siteWorld, volume);
        current = null;
        SiteStage.Activation activation = activateSite(siteId);
        DemoSite.Cell at = assignment.viewpoint().at();
        originX += at.x();
        originY += at.y();
        originZ += at.z();
        removeSparring();
        incomingShot = null;
        bowActor = null;
        lastTrail = null;
        arrowSpeed = -1L;
        impactTarget = null;
        walkIns.clear(world);
        siteStage.sweep(Set.of());
        next.build(world, originX, originY, originZ);
        current = next;
        String camera = next.followCamera() ? followJson(next.camera()) : json(absolute(next.camera()));
        return "ADAPT_QA DEMO SET " + name + " {\"site\":\"" + activation.site().id() + "\",\"viewpoint\":\""
                + assignment.viewpoint().id() + "\",\"by\":\"" + assignment.by() + "\",\"switched\":" + activation.switched()
                + ",\"origin\":" + originJson() + ",\"actor\":" + json(absolute(next.actorStart())) + ",\"camera\":" + camera
                + ",\"cleared\":" + cleared.total() + ",\"refunds\":" + cleared.nodes() + ",\"restored\":" + activation.restored()
                + ",\"journal\":" + activation.journal() + ",\"newChunks\":" + siteStage.newChunks() + "}";
    }

    /** {@code demo site-build <id>}: starts the job on the first call, polls it on later ones. */
    public String siteBuild(String id) {
        if (siteBuild != null && !siteBuild.finished() && !siteBuild.id().equals(id)) {
            throw new IllegalStateException("site-build " + siteBuild.id() + " is running");
        }
        if (siteBuild == null || !siteBuild.id().equals(id)) {
            siteBuild = SiteBuild.start(plugin, siteStage, id);
        }
        return siteBuild.poll();
    }

    /**
     * {@code demo site-audit <id> [page <n>]}: starts the audit on the first call and polls it on later ones; once the
     * finished reply has been given, pages stay readable and the next plain call starts a new audit.
     */
    public String siteAudit(String id, Integer page) {
        if (siteAudit != null && !siteAudit.finished() && !siteAudit.site().equals(id)) {
            throw new IllegalStateException("site-audit " + siteAudit.site() + " is running");
        }
        if (page != null) {
            if (siteAudit == null || !siteAudit.site().equals(id)) {
                throw new IllegalStateException("no site-audit of " + id + " has run on this stage");
            }
            return siteAudit.page(page);
        }
        if (siteAudit == null || !siteAudit.site().equals(id) || siteAudit.finished() && restartAudit) {
            DemoSite site = siteStage.resolve(id, true);
            DemoSites.WorldConfig config = siteStage.sites().config();
            boolean takesOpen = !site.skills().isEmpty() || site.id().equals(config.defaultSite()) || site.id().equals(config.netherSite());
            restartAudit = false;
            siteAudit = SiteAudit.start(plugin, site, config.openSets(), takesOpen, (set, viewpoint) -> auditBuild(id, set, viewpoint),
                    () -> site(id));
        }
        String reply = siteAudit.poll();
        restartAudit = siteAudit.finished();
        return reply;
    }

    /** One audit unit: the set built at the viewpoint, or with no set the viewpoint on the restored site. */
    private SiteAudit.Built auditBuild(String siteId, String set, String viewpointId) {
        if (set == null) {
            site(siteId);
            DemoSite.Cell at = siteStage.current().viewpoint(viewpointId).at();
            Location actor = new Location(world, originX + at.x() + 0.5, originY + at.y(), originZ + at.z() + 0.5, DemoSet.FACING_NORTH, 0f);
            return new SiteAudit.Built(world, actor, null);
        }
        set(set, siteId, viewpointId, null);
        Location actor = absolute(current.actorStart());
        DemoSet.Pose pose = current.camera();
        // a follow pose turns with the actor: its yaw and pitch are offsets, as in the editor's track_entity frame
        Location camera = current.followCamera()
                ? new Location(world, actor.getX() + pose.x(), actor.getY() + pose.y(), actor.getZ() + pose.z(), actor.getYaw() + pose.yaw(),
                        actor.getPitch() + pose.pitch())
                : absolute(pose);
        return new SiteAudit.Built(world, actor, camera);
    }

    public String siteDigest(String id) {
        return siteStage.siteDigest(id);
    }

    /** {@code demo sightline}: coordinates relative to the current origin (the set's viewpoint, or the anchor after demo site). */
    public String sightline(double x, double y, double z, double tx, double ty, double tz) {
        return siteStage.sightline(new DemoSite.Cell(originX, originY, originZ), x, y, z, tx, ty, tz);
    }

    public String worlds() {
        return siteStage.worlds();
    }

    private SiteStage.Activation activateSite(String id) {
        SiteStage.Activation activation = siteStage.activate(id);
        DemoSite.Cell anchor = activation.site().anchor();
        world = activation.world();
        originX = anchor.x();
        originY = anchor.y();
        originZ = anchor.z();
        if (activation.switched()) {
            current = null;
        }
        return activation;
    }

    private String originJson() {
        return "{\"world\":\"" + siteStage.current().world() + "\",\"x\":" + originX + ",\"y\":" + originY + ",\"z\":" + originZ + "}";
    }

    public String actor(String playerName, boolean opponent) {
        requireSet();
        Player player = onlinePlayer(playerName);
        player.setGameMode(GameMode.SURVIVAL);
        player.closeInventory();
        player.getInventory().clear();
        player.getInventory().setHeldItemSlot(0);
        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }
        Map<Attribute, Double> bases = actorBases.computeIfAbsent(player.getUniqueId(), ignored -> new HashMap<>());
        for (Attribute attribute : SCENE_ATTRIBUTES) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null) {
                double base = bases.computeIfAbsent(attribute, ignored -> instance.getBaseValue());
                if (instance.getBaseValue() != base) {
                    instance.setBaseValue(base);
                }
            }
        }
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.setCompassTarget(world.getSpawnLocation());
        player.setHealth(Objects.requireNonNull(player.getAttribute(FixtureVersion.MAX_HEALTH)).getValue());
        player.setAbsorptionAmount(0D);
        player.setFallDistance(0f);
        hideNameTag(player);
        player.teleport(absolute(opponent ? current.opponentStart() : current.actorStart()));
        incomingShot = null;
        bowActor = null;
        lastTrail = null;
        arrowSpeed = -1L;
        impactTarget = null;
        walkIns.clear(world);
        siteStage.sweep(sparringIds);
        player.setLevel(0);
        player.setExp(0f);
        player.setTotalExperience(0);
        player.setRemainingAir(player.getMaximumAir());
        player.setFireTicks(0);
        player.setArrowsInBody(0);
        player.updateInventory();
        return "ADAPT_QA DEMO ACTOR " + playerName;
    }

    public String park(String playerName) {
        requireSite();
        Player player = onlinePlayer(playerName);
        player.setGameMode(GameMode.SPECTATOR);
        DemoSite site = siteStage.current();
        DemoSite.Cell anchor = site.anchor();
        player.teleport(new Location(world, anchor.x() + 0.5, anchor.y() + 10, anchor.z() + site.box().z2() + 14.5, 180f, 20f));
        return "ADAPT_QA DEMO PARK " + playerName;
    }

    public String sparring() {
        requireSet();
        removeSparring();
        for (DemoSet.Sparring spawn : current.sparring()) {
            Location location = new Location(world, originX + spawn.x(), originY + spawn.y(), originZ + spawn.z());
            Entity entity = world.spawnEntity(location, EntityType.valueOf(spawn.entityType()), false);
            DemoMobs.prepareSparring(entity, spawn.still());
            sparringIds.add(entity.getUniqueId());
        }
        return "ADAPT_QA DEMO SPARRING " + sparringIds.size();
    }

    public String hit(String playerName, String amount) {
        requireSet();
        double damage = Double.parseDouble(amount);
        Player player = onlinePlayer(playerName);
        LivingEntity source = nearestSparring(player);
        if (source == null) {
            player.damage(damage);
        } else {
            player.damage(damage, source);
        }
        return "ADAPT_QA DEMO HIT " + playerName + " " + amount;
    }

    public String sync(String playerName) {
        onlinePlayer(playerName).updateInventory();
        return "ADAPT_QA DEMO SYNC " + playerName;
    }

    /** Read-only count of the blocks matching a vanilla block predicate in a box given relative to the origin, corners inclusive. */
    public String countBlocks(Player player, int dx1, int dy1, int dz1, int dx2, int dy2, int dz2, String predicateText) {
        requireSite();
        if (!player.getWorld().equals(world)) {
            throw new IllegalStateException(player.getName() + " is not in the site world");
        }
        BlockPredicate predicate = BlockPredicate.parse(predicateText);
        Tag<Material> tag = null;
        Material material = null;
        if (predicate.tag()) {
            tag = Bukkit.getTag(Tag.REGISTRY_BLOCKS, Objects.requireNonNull(NamespacedKey.fromString(predicate.id())), Material.class);
            if (tag == null) {
                throw new IllegalArgumentException("Unknown block tag #" + predicate.id());
            }
        } else {
            material = Material.matchMaterial(predicate.id());
            if (material == null || !material.isBlock()) {
                throw new IllegalArgumentException("Unknown block " + predicate.id());
            }
        }
        long volume = (long) (Math.abs(dx2 - dx1) + 1) * (Math.abs(dy2 - dy1) + 1) * (Math.abs(dz2 - dz1) + 1);
        if (volume > MAX_COUNT_VOLUME) {
            throw new IllegalArgumentException("count-blocks box of " + volume + " blocks is larger than " + MAX_COUNT_VOLUME);
        }
        int count = 0;
        for (int x = Math.min(dx1, dx2); x <= Math.max(dx1, dx2); x++) {
            for (int y = Math.min(dy1, dy2); y <= Math.max(dy1, dy2); y++) {
                for (int z = Math.min(dz1, dz2); z <= Math.max(dz1, dz2); z++) {
                    Block block = world.getBlockAt(originX + x, originY + y, originZ + z);
                    Material type = block.getType();
                    if ((tag != null ? tag.isTagged(type) : type == material) && predicate.statesMatch(block.getBlockData().getAsString())) {
                        count++;
                    }
                }
            }
        }
        return ProbeFormat.countBlocks(count, (int) volume, predicateText);
    }

    /** Fields of every entity the selector matches, run as the console; positions are relative to the origin. */
    public String entity(String selector, String fieldList) {
        requireSite();
        List<String> fields = EntityProbe.fields(fieldList);
        List<Entity> entities = new java.util.ArrayList<>(Bukkit.selectEntities(Bukkit.getConsoleSender(), selector));
        entities.removeIf(BackdropGuard::backdrop);
        return ProbeFormat.entity(entities.size(), EntityProbe.describe(entities, fields, originX, originY, originZ).toString());
    }

    /**
     * Summons a held mob at an origin-relative point, pushed out along the actor's bearing to it when it is too near, with
     * the studio actor as its goal once let go. "demo set" and "demo actor" remove it.
     */
    public String walkin(String tag, double x, double y, double z, String type, String nbt) {
        requireSet();
        String actorName = Fixtures.studioActor();
        WalkIns.Stage stage = new WalkIns.Stage(world, originX, originY, originZ, siteStage.snapshot().volumeBounds(),
                siteStage.penBounds());
        return walkIns.spawn(stage, onlinePlayer(actorName), tag, x, y, z, type, nbt);
    }

    /**
     * The same incoming attack is used for the ordinary and learned takes. Only a real approach
     * by the actor releases it. The server resolves the trajectory, collision, damage and drops.
     */
    public String prepareGhastShot() {
        requireSet();
        Player actor = onlinePlayer(Fixtures.studioActor());
        Ghast ghast = null;
        Location aim = null;
        for (Entity nearby : actor.getNearbyEntities(20, 12, 20)) {
            if (nearby instanceof Ghast candidate && candidate.getScoreboardTags().contains("demoShooter")) {
                if (ghast != null) {
                    throw new IllegalStateException("Ambiguous ghast");
                }
                ghast = candidate;
            }
            if (nearby.getType() == EntityType.MARKER && nearby.getScoreboardTags().contains("demoImpact")) {
                if (aim != null) {
                    throw new IllegalStateException("Ambiguous point of impact");
                }
                aim = nearby.getLocation();
            }
        }
        if (ghast == null || aim == null || ghast.getEyeLocation().distanceSquared(aim) < 16D) {
            throw new IllegalStateException("Expected one ghast and a clear firing distance");
        }
        incomingShot = new IncomingShot(actor.getUniqueId(), actor.getLocation(), ghast, aim);
        return "ADAPT_QA DEMO GHAST-SHOT ready";
    }

    private record IncomingShot(UUID actor, Location start, Ghast ghast, Location aim) {
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void approachingGhast(PlayerMoveEvent event) {
        IncomingShot shot = incomingShot;
        Location to = event.getTo();
        if (shot == null || !event.getPlayer().getUniqueId().equals(shot.actor()) || to == null
                || !shot.start().getWorld().equals(to.getWorld()) || shot.start().getZ() - to.getZ() < 0.8D) {
            return;
        }
        incomingShot = null;
        if (!shot.ghast().isValid() || !shot.ghast().getWorld().equals(to.getWorld())) {
            return;
        }
        Location eye = shot.ghast().getEyeLocation();
        Vector direction = shot.aim().toVector().subtract(eye.toVector()).normalize();
        Location muzzle = eye.add(direction.clone().multiply(2.5D));
        world.spawn(muzzle, LargeFireball.class, ball -> {
            ball.setShooter(shot.ghast());
            ball.setDirection(direction);
            ball.setVelocity(direction.clone().multiply(0.45D));
            ball.setYield(1F);
            ball.addScoreboardTag("demoIncoming");
        });
        world.playSound(muzzle, "minecraft:entity.ghast.shoot", 1F, 1F);
    }

    /** A real skeleton launches on the first bow draw. Warmup shots use the same arrow and flight. */
    public String archer(boolean warmup) {
        requireSet();
        Player player = onlinePlayer(Fixtures.studioActor());
        Skeleton skeleton = archerNear(player);
        if (warmup) {
            shoot(skeleton, player, false);
        } else {
            lastTrail = null;
            bowActor = player.getUniqueId();
        }
        return "ADAPT_QA DEMO ARCHER " + (warmup ? "warmup" : "ready");
    }

    private Skeleton archerNear(Player player) {
        List<Skeleton> archers = player.getNearbyEntities(32, 16, 32).stream()
                .filter(Skeleton.class::isInstance).map(Skeleton.class::cast)
                .filter(skeleton -> skeleton.getScoreboardTags().contains("demoArcher")).toList();
        if (archers.size() != 1 || archers.getFirst().getLocation().distanceSquared(player.getLocation()) < 16D) {
            throw new IllegalStateException("Expected one studio archer at least four blocks away");
        }
        return archers.getFirst();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void answerDraw(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (bowActor == null || !bowActor.equals(player.getUniqueId()) || event.getItem() == null
                || event.getItem().getType() != Material.BOW
                || (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        bowActor = null;
        shoot(archerNear(player), player, true);
    }

    private void shoot(Skeleton skeleton, Player player, boolean measure) {
        Vector flight = player.getLocation().add(0D, 1.1D, 0D).toVector().subtract(skeleton.getEyeLocation().toVector());
        double ticks = flight.length() / 1.4D;
        flight.setY(flight.getY() + 0.025D * ticks * (ticks - 1D));
        Arrow arrow = skeleton.launchProjectile(Arrow.class, flight.normalize().multiply(1.4D));
        arrow.addScoreboardTag(measure ? "demoShot" : "demoWarmup");
        world.playSound(skeleton.getLocation(), "minecraft:entity.skeleton.shoot", 1F, 1F);
        if (measure) {
            ArrowTrail trail = new ArrowTrail(arrow.getLocation());
            lastTrail = trail;
            Bukkit.getScheduler().runTaskTimer(plugin, (BukkitTask task) -> {
                if (lastTrail != trail || !arrow.isValid() || arrow.isInBlock() || arrow.getTicksLived() > 80
                        || !player.isOnline() || player.getWorld() != arrow.getWorld()) {
                    task.cancel();
                    return;
                }
                trail.observe(arrow.getLocation(), player.getLocation());
            }, 1L, 1L);
        }
    }

    /** Measure distance travelled each tick inside the approach, even when a time effect leaves velocity unchanged. */
    private static final class ArrowTrail {
        private Location prior;
        private int samples;
        private double distance;
        private ArrowTrail(Location launch) {
            prior = launch;
        }

        private void observe(Location at, Location player) {
            if (prior.getWorld() == at.getWorld() && prior.distanceSquared(player) <= 36D && at.distanceSquared(player) <= 36D) {
                samples++;
                distance += at.distance(prior);
            }
            prior = at;
        }
    }

    public String arrowFlight() {
        ArrowTrail trail = lastTrail;
        if (trail == null || trail.samples == 0) {
            return "ADAPT_QA DEMO FLIGHT pending";
        }
        return "ADAPT_QA DEMO FLIGHT samples=" + trail.samples + " speedMilli=" + Math.round(trail.distance * 1000D / trail.samples);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void notePlayerArrow(ProjectileLaunchEvent event) {
        if (current != null && event.getEntity() instanceof Arrow arrow && arrow.getWorld() == world
                && arrow.getShooter() instanceof Player player && player.getName().equals(Fixtures.studioActor())) {
            arrowSpeed = Math.round(arrow.getVelocity().length() * 1000D);
        }
    }

    public String arrowSpeed() {
        requireSet();
        return "ADAPT_QA DEMO LAUNCH speedMilli=" + arrowSpeed;
    }

    /** Start an eating or hunger test partway through a fast. Only the current studio actor is eligible. */
    public String ration(int food, int saturation) {
        requireSet();
        Player player = onlinePlayer(Fixtures.studioActor());
        if (player.getWorld() != world || food < 0 || food > 20 || saturation < 0 || saturation > food) {
            throw new IllegalArgumentException("Expected 0 <= saturation <= food <= 20 on the active site");
        }
        player.setSaturation(saturation);
        player.setFoodLevel(food);
        return "ADAPT_QA DEMO RATION food=" + player.getFoodLevel() + " saturation=" + player.getSaturation();
    }

    /** Measure the actor's actual shadow anchors, including temporary diversions that cannot be swapped. */
    public String shadows() {
        requireSet();
        Player player = onlinePlayer(Fixtures.studioActor());
        List<Entity> nearby = player.getNearbyEntities(48D, 20D, 48D);
        Set<UUID> shadows = new HashSet<>();
        double furthest = 0D;
        int x = 0;
        int z = 0;
        for (Entity candidate : nearby) {
            EntityRef ref = BukkitRefs.entity(candidate);
            if (!candidate.isValid() || !StealthShadowDecoy.isDecoy(ref)
                    || !player.getUniqueId().equals(StealthShadowDecoy.MINION_KIND.ownerOf(ref))) {
                continue;
            }
            shadows.add(candidate.getUniqueId());
            Location at = candidate.getLocation();
            double distance = at.distanceSquared(player.getLocation());
            if (distance >= furthest) {
                furthest = distance;
                x = at.getBlockX() - originX;
                z = at.getBlockZ() - originZ;
            }
        }
        int distracted = 0;
        for (Entity entity : nearby) {
            if (entity instanceof Mob mob && mob.getTarget() != null && shadows.contains(mob.getTarget().getUniqueId())) {
                distracted++;
            }
        }
        return "ADAPT_QA DEMO SHADOWS count=" + shadows.size() + " distracted=" + distracted
                + " distanceCm=" + Math.round(100D * Math.sqrt(furthest)) + " x=" + x + " z=" + z;
    }

    /** The compass can point at a structure independently of the ordinary use of an ender eye. */
    public String compass() {
        requireSet();
        Player player = onlinePlayer(Fixtures.studioActor());
        Location target = player.getCompassTarget();
        Location spawn = world.getSpawnLocation();
        boolean away = target.getWorld() == world && (target.getBlockX() != spawn.getBlockX() || target.getBlockZ() != spawn.getBlockZ());
        return "ADAPT_QA DEMO COMPASS retargeted=" + away + " x=" + target.getBlockX() + " z=" + target.getBlockZ();
    }

    /** Shorten the off-camera swim. Only the submerged studio actor can start with reduced air. */
    public String breath(int ticks) {
        requireSet();
        Player actor = onlinePlayer(Fixtures.studioActor());
        if (actor.getWorld() != world
                || actor.getEyeLocation().getBlock().getType() != Material.WATER
                || ticks < 1 || ticks > actor.getRemainingAir()) {
            throw new IllegalArgumentException("Expected a submerged actor and a lower positive air supply");
        }
        actor.setRemainingAir(ticks);
        return "ADAPT_QA DEMO BREATH ticks=" + actor.getRemainingAir();
    }

    /** Track one subject through a take so a critical roll does not obscure a damage multiplier. */
    public String watchImpact(String tag) {
        requireSet();
        Player actor = onlinePlayer(Fixtures.studioActor());
        List<Entity> targets = actor.getNearbyEntities(64, 32, 64).stream()
                .filter(entity -> entity instanceof LivingEntity && entity.getScoreboardTags().contains(tag)).toList();
        if (targets.size() != 1) {
            throw new IllegalArgumentException("Expected one target for " + tag + ", found " + targets.size());
        }
        impactTarget = targets.getFirst().getUniqueId();
        hits = 0;
        originalDamage = modifiedDamage = finalDamage = 0D;
        impactCause = "NONE";
        return "ADAPT_QA DEMO WATCH-IMPACT " + tag;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    @SuppressWarnings({"deprecation", "removal"})
    public void observeImpact(EntityDamageEvent event) {
        if (impactTarget == null || !impactTarget.equals(event.getEntity().getUniqueId())) {
            return;
        }
        hits++;
        originalDamage = event.getOriginalDamage(EntityDamageEvent.DamageModifier.BASE);
        modifiedDamage = event.getDamage();
        finalDamage = event.getFinalDamage();
        impactCause = event.getCause().name();
    }

    public String impactReport() {
        if (impactTarget == null) {
            throw new IllegalStateException("No impact target selected");
        }
        long percent = originalDamage <= 0D ? 0L : Math.round(100D * modifiedDamage / originalDamage);
        return "ADAPT_QA DEMO IMPACT hits=" + hits + " cause=" + impactCause + " percent=" + percent
                + " original=" + originalDamage + " modified=" + modifiedDamage + " final=" + finalDamage;
    }

    /** Lets the walk-ins of this take go; the recorder sends it before the capture opens. */
    public String walkinGo() {
        return "ADAPT_QA DEMO WALKIN-GO {\"released\":" + walkIns.release() + "}";
    }

    /** Daylight burns walk-ins and sparring mobs on 26.4 even with setShouldBurnInDay off; fire from a player or a block stays. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void sunBurn(EntityCombustEvent event) {
        if (event.getClass() != EntityCombustEvent.class) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity.getScoreboardTags().contains(WalkIns.TAG) || sparringIds.contains(entity.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    public String bearingDash(String playerName, String operation) {
        if (!(current instanceof StructureApproach approach)) {
            throw new IllegalStateException("Bearing Dash requires the discovery structure approach set");
        }
        Player player = onlinePlayer(playerName);
        BearingDashProof proof = approach.bearingDash();
        return switch (operation) {
            case "stage" -> proof.stage(player, absolute(approach.actorStart()));
            case "sample" -> proof.sample(player);
            case "result" -> proof.result();
            case "clear" -> {
                player.teleport(absolute(approach.actorStart()));
                proof.clear();
                yield "ADAPT_QA DEMO BEARING_DASH cleared";
            }
            default -> throw new IllegalArgumentException("Unknown Bearing Dash probe operation " + operation);
        };
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void bearingDashClick(PlayerInteractEvent event) {
        if (event.getAction() == Action.LEFT_CLICK_AIR && current instanceof StructureApproach approach) {
            BearingDashProof proof = approach.bearingDash();
            if (proof != null) {
                proof.trigger(event.getPlayer());
            }
        }
    }

    public String reset() {
        requireSite();
        removeSparring();
        incomingShot = null;
        bowActor = null;
        lastTrail = null;
        arrowSpeed = -1L;
        impactTarget = null;
        walkIns.clear(world);
        current = null;
        SiteStage.Restore restore = siteStage.resetCurrent();
        return "ADAPT_QA DEMO RESET " + siteStage.current().id() + " restored=" + restore.blocks() + " journal=" + restore.journal();
    }

    private static Player onlinePlayer(String name) {
        return Objects.requireNonNull(Bukkit.getPlayerExact(name), "Player not online: " + name);
    }

    private void removeSparring() {
        for (UUID id : sparringIds) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) {
                entity.remove();
            }
        }
        sparringIds.clear();
    }

    private LivingEntity nearestSparring(Player player) {
        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        Location playerLocation = player.getLocation();
        for (UUID id : sparringIds) {
            Entity entity = Bukkit.getEntity(id);
            if (!(entity instanceof LivingEntity living) || !living.isValid() || !living.getWorld().equals(player.getWorld())) {
                continue;
            }
            double distance = living.getLocation().distanceSquared(playerLocation);
            if (distance < best) {
                best = distance;
                nearest = living;
            }
        }
        return nearest;
    }

    private Location absolute(DemoSet.Pose pose) {
        return new Location(world, originX + pose.x(), originY + pose.y(), originZ + pose.z(), pose.yaw(), pose.pitch());
    }

    private static String followJson(DemoSet.Pose pose) {
        return "{\"x\":" + pose.x() + ",\"y\":" + pose.y() + ",\"z\":" + pose.z()
                + ",\"yaw\":" + pose.yaw() + ",\"pitch\":" + pose.pitch() + ",\"follow\":true}";
    }

    private static String json(Location location) {
        return "{\"x\":" + location.getX() + ",\"y\":" + location.getY() + ",\"z\":" + location.getZ()
                + ",\"yaw\":" + location.getYaw() + ",\"pitch\":" + location.getPitch() + "}";
    }

    private static void hideNameTag(Player player) {
        Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();
        Team team = scoreboard.getTeam(TEAM);
        if (team == null) {
            team = scoreboard.registerNewTeam(TEAM);
        }
        team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        team.addEntry(player.getName());
    }

    private void requireSite() {
        if (world == null) {
            throw new IllegalStateException("Run demo set <name> <site> or demo site <id> first");
        }
    }

    private void requireSet() {
        requireSite();
        if (current == null) {
            throw new IllegalStateException("Run demo set <name> <site> first");
        }
    }
}
