package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.pairs.MountPace;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PathSweep;
import art.arcane.adapt.content.mutation.pairs.WeaponStrike;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Kinetics, third ability: a Lancer spear hit that earns the speed bonus opens a joust window in
 * which every creature the rider's body or mount passes takes the same spear hit with its enchantments.
 */
public final class Joust extends PairAbility<Joust.Config> {
  private static final int TICK_MILLIS = 50;
  private static final Id SOUND_GALLOP = Id.minecraft("entity.horse.gallop");

  private final Map<UUID, Stride> strides = new ConcurrentHashMap<>();
  private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();
  private final MountPace pace = new MountPace(playerState());
  private final Map<UUID, Run> runs = new ConcurrentHashMap<>();

  public Joust(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_horse_armor"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().windowMillisByLevel, level) / 1000D, 1), 1);
    statLore(v, byLevel(getConfig().targetsByLevel, level), 2);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 3);
  }

  /** Before Lancer scales the hit: notes the damage and that the spear hit will earn the speed bonus. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    Lancer lancer = owned(Lancer.ID, Lancer.class);
    if (lancer == null || !lancer.isLance(player.inventory().mainHand()) || !lancer.speedBonusActive(player)) {
      return;
    }
    pending.put(player.uuid(), new Pending(target, e.damage()));
  }

  /** After Lancer: the hit's speed bonus is the growth of its damage, and the joust opens on it. */
  @Handle(priority = EventPriority.MONITOR)
  public void after(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Pending hit = pending.remove(player.uuid());
    if (hit == null || e.isCancelled() || !hit.target().uuid().equals(e.entity().uuid())) {
      return;
    }
    double bonus = hit.damage() > 0D ? Math.max(1D, e.damage() / hit.damage()) : 1D;
    fire(player, hit.target(), player.location(), false, new Hit(hit.target(), bonus));
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    PlayerRef player = use.player();
    ItemRef spear = player.inventory().mainHand();
    if (hit == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int ticks = (int) Math.max(1L, byLevel(getConfig().windowMillisByLevel, level) / TICK_MILLIS);
    double share = byLevel(getConfig().shareByLevel, level) * hit.bonus();
    Vec3 heading = heading(player);
    Vec3 push = heading.multiply(getConfig().pushSpeed).withY(getConfig().pushLift);
    Rgb rune = EnchantingPairKit.runeColor(mainEnchantment(spear));
    boolean mounted = player.vehicle() != null;
    Run run = new Run(hit.target().uuid());
    int[] landed = {0};
    stop(player.uuid());
    Subscription sweep = PathSweep.track(player, getConfig().radius, Math.min(ticks, getConfig().maxTicks),
        Math.max(0, byLevel(getConfig().targetsByLevel, level) - 1),
        (PlayerRef mover, LivingRef target) -> strike(mover, target, run, spear.copy(), share, push, rune, landed));
    run.sweep = sweep;
    runs.put(player.uuid(), run);
    start(player, heading, rune, ticks, mounted);
    return Outcome.QUIET;
  }

  private boolean strike(PlayerRef player, LivingRef target, Run run, ItemRef spear, double share, Vec3 push, Rgb rune,
                         int[] landed) {
    boolean player2 = target instanceof PlayerRef;
    if (target.uuid().equals(run.first) || slow(player)) {
      return false;
    }
    if (player2 && run.players >= getConfig().maxPlayers) {
      return false;
    }
    if (!WeaponStrike.strike(this, player, target, spear, share, share * getConfig().playerShare, push)) {
      return false;
    }
    if (player2) {
      run.players++;
    }
    hitFx(player, target, push, rune, landed[0]++ < Signature.ACCENT_CAP);
    return true;
  }

  private boolean slow(PlayerRef player) {
    return speed(player) < getConfig().minSpeed;
  }

  private double speed(PlayerRef player) {
    EntityRef mount = player.vehicle();
    if (mount != null) {
      return pace.speed(player, mount);
    }
    Stride sample = strides.get(player.uuid());
    return sample != null && AdaptApi.clock().tick() - sample.tick <= 1L
        ? KineticsChargeLance.horizontalSpeed(sample.x, sample.z) : 0D;
  }

  private Vec3 heading(PlayerRef player) {
    EntityRef mount = player.vehicle();
    Vec3 ride = mount == null ? Vec3.ZERO : pace.velocity(player, mount);
    Vec3 flat = ride.lengthSquared() > 1.0E-6D ? ride : player.location().direction();
    flat = new Vec3(flat.x(), 0D, flat.z());
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
  }

  private void start(PlayerRef player, Vec3 heading, Rgb rune, int ticks, boolean mounted) {
    Loc at = player.location();
    EnchantingCues.play(this, at, EnchantingDeclarations.CUE_JOUST,
        FxArgs.builder().vector("direction", heading).color("rune", rune).integer("ticks", ticks).flag("mounted", mounted)
            .build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> {
          fx.particle(Particles.ENCHANT, 5, heading.x() * 0.6D, 0.9D, heading.z() * 0.6D, 0.2D, 0.05D);
          if (mounted) {
            fx.sound(SOUND_GALLOP, 0.4F, 1F);
          }
        });
    float yaw = (float) Math.atan2(-heading.x(), heading.z());
    EnchantingPairKit.packMark(this, at.add(0D, 0.9D, 0D), player, PackLook.STREAK, rune, new Vec3(0.4D, 0.4D, 0.4D),
        Quat.axisAngle(0F, 1F, 0F, yaw), Math.min(ticks, 12));
  }

  private void hitFx(PlayerRef player, LivingRef target, Vec3 push, Rgb rune, boolean voiced) {
    Loc contact = FxAnchors.contact(target, player.location());
    Vec3 cut = new Vec3(push.x(), 0D, push.z());
    EnchantingCues.play(this, contact, EnchantingDeclarations.CUE_JOUST_HIT,
        FxArgs.builder().vector("direction", cut).color("rune", rune).flag("voice", voiced).build(),
        FxPriority.COMBAT, player, (FxEmitter fx) -> {
          fx.particle(Particles.CRIT, 4, 0D, 0D, 0D, 0.15D, 0.2D);
          if (voiced) {
            fx.sound(Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.5F, 1.1F);
          }
        });
    EnchantingPairKit.packMark(this, contact, player, PackLook.GLYPH, rune, new Vec3(0.3D, 0.3D, 0.3D), Quat.IDENTITY, 6);
  }

  /** The spear's damage enchantment the streak takes its colour from: the highest level, else Sharpness. */
  private static Id mainEnchantment(ItemRef weapon) {
    Id best = Id.minecraft("sharpness");
    int top = 0;
    for (Map.Entry<Id, Integer> enchant : weapon.enchantments().entrySet()) {
      if (enchant.getValue() > top) {
        top = enchant.getValue();
        best = enchant.getKey();
      }
    }
    return best;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (e.changedPosition() && getActiveLevel(e.player()) > 0) {
      sample(e);
      pace.sample(e.player());
    }
    if (!runs.isEmpty() && runs.containsKey(e.player().uuid()) && slow(e.player())) {
      stop(e.player().uuid());
    }
  }

  /** Horizontal movement summed within one tick, the speed Lancer reads for a rider on foot. */
  private void sample(PlayerMoveEvent e) {
    long tick = AdaptApi.clock().tick();
    double x = e.to().x() - e.from().x();
    double z = e.to().z() - e.from().z();
    Stride previous = strides.get(e.player().uuid());
    if (previous != null && previous.tick == tick) {
      x += previous.x;
      z += previous.z;
    }
    strides.put(e.player().uuid(), new Stride(tick, x, z));
  }

  /** Taking damage ends the joust. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!runs.isEmpty() && e.entity() instanceof PlayerRef player && e.damage() > 0D && !e.isCancelled()) {
      stop(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    stop(id);
    pending.remove(id);
    strides.remove(id);
  }

  private void stop(UUID player) {
    Run run = runs.remove(player);
    if (run != null && run.sweep != null) {
      run.sweep.cancel();
    }
  }

  @Override
  public void unregister() {
    for (UUID id : runs.keySet()) {
      stop(id);
    }
    pending.clear();
    strides.clear();
    super.unregister();
  }

  private record Stride(long tick, double x, double z) {
  }

  private record Pending(LivingRef target, double damage) {
  }

  private record Hit(LivingRef target, double bonus) {
  }

  private static final class Run {
    final UUID first;
    int players;
    Subscription sweep;

    Run(UUID first) {
      this.first = first;
    }
  }

  @ConfigDescription("After a spear hit at Lancer's speed you keep your speed and every creature you pass takes the spear's hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds the joust lasts at levels 1, 2 and 3.", impact = "Higher values ride through longer lines.")
    long[] windowMillisByLevel = {1000L, 1500L, 2000L};
    @ConfigDoc(value = "Most creatures one joust strikes at levels 1, 2 and 3.", impact = "Higher values cut through bigger packs.")
    int[] targetsByLevel = {4, 6, 8};
    @ConfigDoc(value = "Share of the spear hit, Lancer bonus included, each creature takes at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] shareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Blocks around the rider or mount a creature may be and still be struck.", impact = "Higher values strike creatures farther from the path.")
    double radius = 1.5D;
    @ConfigDoc(value = "Share of the strike a player takes.", impact = "Higher values make the joust stronger in PvP.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Most players one joust strikes.", impact = "Higher values let it run through player crowds.")
    int maxPlayers = 3;
    @ConfigDoc(value = "Horizontal speed in blocks per tick below which the joust ends; match Lancer's minimum speed.", impact = "Higher values end the joust sooner.")
    double minSpeed = 0.12D;
    @ConfigDoc(value = "Longest the path sweep runs, in ticks.", impact = "Higher values allow longer windows.")
    int maxTicks = 40;
    @ConfigDoc(value = "Speed each struck creature is pushed along the path, in blocks per tick.", impact = "Higher values throw creatures farther.")
    double pushSpeed = 0.3D;
    @ConfigDoc(value = "Upward speed each struck creature is given.", impact = "Higher values lift creatures more.")
    double pushLift = 0.1D;
  }
}
