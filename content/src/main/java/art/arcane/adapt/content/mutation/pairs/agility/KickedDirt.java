package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Excavation, third ability: a recovery jump off soft ground kicks a clod at each of the creatures
 * that hit you in the last three seconds, up to one, two or three of them. Each clod hits for Clod Hurler's damage
 * with your best shovel and blinds mobs.
 */
public final class KickedDirt extends PairAbility<KickedDirt.Config> {
  private static final Id CUE = Id.adapt("agility/kicked_dirt");
  private static final Id CUE_BURST = Id.adapt("agility/kicked_dirt_burst");
  private static final int CLOD_FLIGHT_TICKS = 6;
  private static final double CLOD_GRAVITY = 0.04D;
  private static final Id BLINDNESS = Id.minecraft("blindness");
  private final AgilityMoves.KipSpotter kips = new AgilityMoves.KipSpotter(this, this::watchesKip, this::onKip);
  private final Map<UUID, Map<UUID, Strike>> attackers = playerState();

  /** One recent attacker and the tick it last hit. */
  private record Strike(LivingRef attacker, long tick) {
  }

  public KickedDirt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("coarse_dirt"));
    requires(ExcavationClodHurler.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().targetsByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().blindTicksByLevel, level) * 50L, 1), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void struck(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && e.damager() instanceof LivingRef attacker
        && !attacker.uuid().equals(player.uuid()) && getActiveLevel(player) > 0) {
      Map<UUID, Strike> recent = attackers.computeIfAbsent(player.uuid(), (UUID id) -> new LinkedHashMap<>());
      recent.remove(attacker.uuid());
      recent.put(attacker.uuid(), new Strike(attacker, AgilityMoves.now()));
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerMoveEvent e) {
    kips.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerMoveEvent e) {
    kips.after(e);
  }

  private boolean watchesKip(PlayerRef player) {
    return getActiveLevel(player) > 0 && !attackers.getOrDefault(player.uuid(), Map.of()).isEmpty()
        && ExcavationSoftFall.isSoftGround(player.world().blockAt(player.location()).relative(BlockFace.DOWN).type());
  }

  private void onKip(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  /** The attackers of the last few seconds still in reach, newest first, up to {@code cap}. */
  private List<LivingRef> recent(PlayerRef player, int cap) {
    Map<UUID, Strike> hits = attackers.remove(player.uuid());
    if (hits == null) {
      return List.of();
    }
    long now = AgilityMoves.now();
    double reach = getConfig().range * getConfig().range;
    List<Strike> strikes = new ArrayList<>(hits.values());
    Collections.reverse(strikes);
    List<LivingRef> found = new ArrayList<>();
    for (Strike strike : strikes) {
      LivingRef attacker = strike.attacker();
      if (found.size() < cap && now - strike.tick() <= getConfig().attackWindowTicks && attacker.isValid()
          && !attacker.isDead() && attacker.location().sameWorld(player.location())
          && attacker.location().position().distanceSquared(player.location().position()) <= reach) {
        found.add(attacker);
      }
    }
    return found;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    ExcavationClodHurler hurler = owned(ExcavationClodHurler.ID, ExcavationClodHurler.class);
    List<LivingRef> targets = recent(player, (int) byLevel(getConfig().targetsByLevel, level));
    if (hurler == null || targets.isEmpty()) {
      return Outcome.MISSED;
    }
    double damage = ExcavationEarthMover.scaledDamage(player,
        hurler.damageMultiplier(hurler.getLevelPercent(hurler.getActiveLevel(player))));
    BlockStateRef ground = player.world().blockAt(player.location()).relative(BlockFace.DOWN).state();
    int thrown = 0;
    for (LivingRef target : targets) {
      if (TargetRules.harmable(this, player, target) && getActiveDamageLevel(player, target) > 0) {
        clod(player, target, ground, damage, level);
        thrown++;
      }
    }
    if (thrown == 0) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "agility.kicked-dirt.clods", thrown);
    return Outcome.QUIET;
  }

  private void clod(PlayerRef player, LivingRef target, BlockStateRef ground, double damage, int level) {
    if (!(target instanceof PlayerRef)) {
      target.addEffect(EffectInstance.of(BLINDNESS, (int) byLevel(getConfig().blindTicksByLevel, level), 0));
    }
    AbilityDamage.deal(target, damage, player);
    Vec3 line = target.eyeLocation().position().subtract(player.location().position());
    Loc foot = player.location().add(0D, 0.3D, 0D);
    boolean thrown = false;
    if (ThrownPort.current().available() && line.lengthSquared() > 1.0E-4D) {
      Vec3 aim = target.eyeLocation().position().subtract(foot.position());
      Vec3 velocity = aim.multiply(1D / CLOD_FLIGHT_TICKS).add(0D, CLOD_GRAVITY * (CLOD_FLIGHT_TICKS + 1) / 2D, 0D);
      thrown = ThrownPort.current().throwBlock(player, ground, foot, velocity,
          ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_BLOCK).spin(30D).gravity(CLOD_GRAVITY).lifetimeTicks(CLOD_FLIGHT_TICKS * 2)
              .onHit((ThrownHit hit) -> burst(player, target, ground))
              .build()).isPresent();
    }
    cue(player.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).id("block", ground.type())
        .number("dx", line.x()).number("dy", line.y()).number("dz", line.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      Loc at = player.location().add(0D, 0.2D, 0D);
      Looks.tetherRig(this, at, at.add(line.x(), line.y(), line.z()), 8, Rgb.of(0x8A6A4A), FxKind.AESTHETIC, player);
      fx.particle(Particles.blockCrack(ground), 6, 0, 0.2D, 0, 0.2D, 0.05D).sound(Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 1.2F);
    });
    if (!thrown) {
      burst(player, target, ground);
    }
  }

  private void burst(PlayerRef player, LivingRef target, BlockStateRef ground) {
    cue(target.eyeLocation(), new FxCue(CUE_BURST, FxArgs.builder().id("ability", getId()).id("block", ground.type()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.POOF, 4, 0.2D));
  }

  @ConfigDescription("A recovery jump off soft ground throws a blinding clod at each creature that just hit you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most recent attackers one jump answers at levels 1, 2 and 3.", impact = "Higher values answer bigger crowds.")
    int[] targetsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks mobs stay blind at levels 1, 2 and 3.", impact = "Higher values buy more time to escape.")
    long[] blindTicksByLevel = {40L, 50L, 60L};
    @ConfigDoc(value = "Ticks an attack stays recent enough to be answered.", impact = "Higher values answer older hits.")
    long attackWindowTicks = 60L;
    @ConfigDoc(value = "Farthest the attacker can be for the clod to reach, in blocks.", impact = "Higher values reach attackers further away.")
    double range = 10D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
