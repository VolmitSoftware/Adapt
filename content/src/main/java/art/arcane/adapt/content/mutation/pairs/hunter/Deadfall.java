package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.adaptation.axe.AxeTopple;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Axes, first ability: a Timberfall felling with a hostile ahead brings the trunk down along the ground
 * the way Timberfall's own topple falls, and every creature the line lands on is hurt, pinned, ramped and trailed.
 */
public final class Deadfall extends PairAbility<Deadfall.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id BREAK_DOOR = Id.minecraft("entity.zombie.break_wooden_door");

  /** The log type each player last broke with an axe, since the felled logs are air once the felling is heard. */
  private final Map<UUID, Id> lastLog = new ConcurrentHashMap<>();

  public Deadfall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dark_oak_log"));
    requires(Timberfall.ID, ApexPredator.ID);
    AxeFelling.onFelled(getId(), this::felled);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().pinTicksByLevel, level) * 50L, 1), 2);
    statLore(v, byLevel(getConfig().stacksByLevel, level), 3);
    statLore(v, byLevel(getConfig().lengthCapByLevel, level), 4);
    statLore(v, Format.duration(cooldownMillis(level), 0), 5);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    Id type = e.block().type();
    if (!e.isCancelled() && ItemKinds.isLog(type) && getActiveLevel(e.player()) > 0) {
      lastLog.put(e.player().uuid(), type);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    lastLog.remove(e.player().uuid());
  }

  private void felled(PlayerRef player, Adaptation<?> by, BlockRef base, List<BlockRef> naturalLogs) {
    if (!isRuntimeRegistered() || !(by instanceof Timberfall) || getActiveLevel(player) <= 0) {
      return;
    }
    int trunk = naturalLogs.size() + 1;
    if (trunk < getConfig().minTrunkLogs || !preyAhead(player)) {
      return;
    }
    fire(player, null, base.location(), false, new Fall(base, trunk));
  }

  /** A hostile creature within range inside the cone round where the player looks, measured on the level. */
  private boolean preyAhead(PlayerRef player) {
    double range = getConfig().range;
    Vec3 eye = player.eyeLocation().position();
    Vec3 look = flat(player.eyeLocation().direction());
    double cosHalf = Math.cos(Math.toRadians(getConfig().coneDegrees / 2D));
    for (EntityRef nearby : player.world().nearbyEntities(eye, range, range, range)) {
      if (!(nearby instanceof LivingRef living) || living instanceof PlayerRef || living.isDead()
          || !living.has(EntityTrait.ENEMY)) {
        continue;
      }
      Vec3 to = living.location().position().subtract(eye);
      Vec3 level = flat(to);
      if (to.length() <= range && (level.lengthSquared() < 1.0E-6D || look.dot(level) >= cosHalf)) {
        return true;
      }
    }
    return false;
  }

  @Override
  public Outcome run(BlockUse use) {
    Fall fall = context(Fall.class);
    PlayerRef player = use.player();
    if (fall == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    BlockRef stump = fall.stump();
    Vec3 from = new Vec3(stump.x() + 0.5D, stump.y(), stump.z() + 0.5D);
    Vec3 away = AxeFidelity.tipDirection(player.location().position(), from);
    List<Vec3> line = line(stump.world(), from, away, Math.min(fall.trunk(), byLevel(getConfig().lengthCapByLevel, level)));
    if (line.isEmpty()) {
      return Outcome.MISSED;
    }
    Id log = lastLog.getOrDefault(player.uuid(), OAK_LOG);
    int fallTicks = getConfig().fallTicks;
    Loc at = new Loc(stump.world(), from.x(), from.y(), from.z());
    Vec3 end = line.get(line.size() - 1);
    cue(at, new FxCue(HunterPairCues.DEADFALL, FxArgs.builder().vector("direction", away).integer("length", line.size())
            .integer("ticks", fallTicks).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .sound(Sounds.BLOCK_WOOD_BREAK, 0.9F, 0.7F)
            .line(Particles.dust(SkillMaterial.HUNTER_HIDE, 0.6F), end.x(), end.y() + 0.1D, end.z(), line.size() * 2));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    Runnable land = () -> land(player, at, line, level, log);
    if (!AdaptApi.scheduler().runAt(at, land, fallTicks)) {
      land.run();
    }
    return Outcome.QUIET;
  }

  /**
   * The cells the trunk lies along from the stump, one per log: it climbs a single block, drops into a single dip
   * and stops at the first wall more than one block high.
   */
  private List<Vec3> line(WorldRef world, Vec3 from, Vec3 away, int length) {
    List<Vec3> cells = new ArrayList<>(length);
    int y = (int) Math.floor(from.y());
    for (int i = 1; i <= length; i++) {
      Vec3 at = from.add(away.multiply(i));
      int x = (int) Math.floor(at.x());
      int z = (int) Math.floor(at.z());
      if (world.blockAt(x, y, z).isSolid()) {
        if (world.blockAt(x, y + 1, z).isSolid()) {
          break;
        }
        y++;
      } else if (!world.blockAt(x, y - 1, z).isSolid() && world.blockAt(x, y - 2, z).isSolid()) {
        y--;
      }
      cells.add(new Vec3(at.x(), y, at.z()));
    }
    return cells;
  }

  private void land(PlayerRef player, Loc stump, List<Vec3> line, int level, Id log) {
    if (!player.isOnline()) {
      return;
    }
    List<LivingRef> struck = struck(player, stump, line);
    Config config = getConfig();
    double damage = byLevel(config.damageByLevel, level);
    int pinTicks = byLevel(config.pinTicksByLevel, level);
    int stacks = byLevel(config.stacksByLevel, level);
    ApexPredator apex = HunterKit.apex(player);
    long holdUntil = System.currentTimeMillis() + (pinTicks * 50L) + (apex == null ? 0L : apex.getDecayMillis());
    StalkersTrail stalkers = HunterKit.stalkers(player);
    for (LivingRef target : struck) {
      boolean rival = target instanceof PlayerRef;
      double dealt = rival ? damage * config.playerDamageShare
          : damage * (HunterBigGameHunter.isLargeQuarry(target) ? config.bigGameMultiplier : 1D);
      AdaptApi.scheduler().runEntity(target, () -> {
        if (!target.isValid() || target.isDead()) {
          return;
        }
        AbilityDamage.deal(target, dealt, player);
        if (target.isDead()) {
          return;
        }
        if (rival) {
          target.addEffect(EffectInstance.of(SLOWNESS, config.playerSlowTicks, config.playerSlowAmplifier));
          return;
        }
        Roots.apply(this, target, pinTicks, player, 0D);
        HunterRamp.floor(player, target.uuid(), stacks, holdUntil);
        if (stalkers != null) {
          stalkers.refresh(player, target);
        }
      });
    }
    if (!struck.isEmpty() && !(struck.get(0) instanceof PlayerRef)) {
      HunterRamp.raise(player, struck.get(0), stacks);
    }
    Vec3 end = line.get(line.size() - 1);
    Vec3 mid = stump.position().add(end.subtract(stump.position()).multiply(0.5D));
    ItemOps items = AdaptApi.platform().host().items();
    cue(stump, new FxCue(HunterPairCues.DEADFALL, FxArgs.builder().flag("impact", true).integer("hits", struck.size())
            .vector("to", end).id("log", log).id("leaves", leaves(log)).integer("ticks", byLevel(config.pinTicksByLevel, level)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .sound(BREAK_DOOR, 0.8F, 0.8F)
            .line(Particles.blockCrack(items.blockState(log)), end.x(), end.y() + 0.3D, end.z(), 3 * line.size())
            .particle(Particles.blockCrack(items.blockState(leaves(log))), 2 * line.size(), mid.x() - stump.x(),
                mid.y() - stump.y() + 1.2D, mid.z() - stump.z(), 0.6D, 0.02D));
    addStat(player, "hunter.deadfall.pinned", struck.size());
  }

  /** Creatures under the fallen line, nearest the stump first, at most the target cap, by the protection rules. */
  private List<LivingRef> struck(PlayerRef player, Loc stump, List<Vec3> line) {
    Vec3 end = line.get(line.size() - 1);
    Vec3 mid = stump.position().add(end.subtract(stump.position()).multiply(0.5D));
    double reach = (line.size() / 2D) + getConfig().hitWidth + 1D;
    List<LivingRef> struck = new ArrayList<>();
    for (EntityRef nearby : stump.world().nearbyEntities(mid, reach, reach, reach)) {
      if (!(nearby instanceof LivingRef living) || living.uuid().equals(player.uuid()) || living.isDead()
          || !under(living.location().position(), line) || !TargetRules.harmable(this, player, living)
          || (!(living instanceof PlayerRef) && TargetRules.claimed(living))) {
        continue;
      }
      struck.add(living);
    }
    struck.sort(Comparator.comparingDouble((LivingRef living) -> living.location().position().distanceSquared(stump.position())));
    return struck.size() > getConfig().maxTargets ? List.copyOf(struck.subList(0, getConfig().maxTargets)) : struck;
  }

  private boolean under(Vec3 feet, List<Vec3> line) {
    double width = getConfig().hitWidth;
    for (Vec3 cell : line) {
      double dx = feet.x() - cell.x();
      double dz = feet.z() - cell.z();
      double dy = feet.y() - cell.y();
      if ((dx * dx) + (dz * dz) <= width * width && dy >= -1D && dy <= 1.5D) {
        return true;
      }
    }
    return false;
  }

  /** The leaves that grow on {@code log}'s tree, for the leaf flutter; oak leaves for a log type with none. */
  static Id leaves(Id log) {
    String path = log.path().replace("stripped_", "");
    return path.endsWith("_log") ? Id.minecraft(path.substring(0, path.length() - 4) + "_leaves") : Id.minecraft("oak_leaves");
  }

  private static Vec3 flat(Vec3 vector) {
    Vec3 level = new Vec3(vector.x(), 0D, vector.z());
    return level.lengthSquared() < 1.0E-6D ? level : level.normalize();
  }

  /** A natural tree felled from {@code stump}, {@code trunk} logs long. */
  private record Fall(BlockRef stump, int trunk) {
  }

  @ConfigDescription("Felling a tree with a hostile ahead drops the trunk on everything in its line: damage, a pin, Apex Predator stacks and the blood trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks the fallen trunk reaches at levels 1, 2 and 3; a shorter trunk reaches its own length.", impact = "Higher values catch more of a pack.")
    int[] lengthCapByLevel = {6, 8, 10};
    @ConfigDoc(value = "Damage each creature under the trunk takes at levels 1, 2 and 3.", impact = "Higher values make the fall a kill on weak mobs.")
    double[] damageByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Damage multiplier on big game such as hoglins, ravagers and bosses.", impact = "Higher values favour hunting large quarry.")
    double bigGameMultiplier = 1.5D;
    @ConfigDoc(value = "Ticks a creature stays pinned under the trunk at levels 1, 2 and 3; 20 ticks is 1 s.", impact = "Higher values leave the pack in reach longer.")
    int[] pinTicksByLevel = {30, 40, 50};
    @ConfigDoc(value = "Apex Predator stacks each creature under the trunk starts at, at levels 1, 2 and 3.", impact = "Higher values open the ramp further.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Full width in degrees of the cone round your look that a hostile must stand in.", impact = "Wider cones trigger on mobs further to the side.")
    double coneDegrees = 40D;
    @ConfigDoc(value = "Blocks a hostile may stand from you and still set off the fall.", impact = "Higher values trigger from further away.")
    double range = 10D;
    @ConfigDoc(value = "Most creatures one fall can strike.", impact = "Higher values catch bigger packs.")
    int maxTargets = 8;
    @ConfigDoc(value = "Logs a felled trunk needs before it falls on anything.", impact = "Higher values ignore small trees.")
    int minTrunkLogs = 3;
    @ConfigDoc(value = "Blocks either side of the trunk's line that a creature's feet may stand and still be struck.", impact = "Higher values make the line easier to land.")
    double hitWidth = 0.9D;
    @ConfigDoc(value = "Ticks between the felling and the trunk landing; matches Timberfall's topple.", impact = "Lower values give less time to step out of the line.")
    int fallTicks = AxeTopple.FALL_TICKS;
    @ConfigDoc(value = "Share of the damage a player under the trunk takes. 0.5 is half.", impact = "Higher values make the fall stronger in PvP.")
    double playerDamageShare = 0.5D;
    @ConfigDoc(value = "Ticks of Slowness a player under the trunk gets instead of a pin.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier for a player under the trunk; 1 is Slowness II.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
