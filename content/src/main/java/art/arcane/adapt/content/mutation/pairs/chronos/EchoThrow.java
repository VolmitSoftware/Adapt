package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosTemporalEcho;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Axes, second ability: Temporal Echo replays a Worldsplitter throw. A second after the axe first
 * strikes, its afterimage repeats the direct hit and the ground smash where the first victim now stands.
 */
public final class EchoThrow extends PairAbility<EchoThrow.Config> {
  static final Id CUE = Id.adapt("chronos/echo_throw");
  private static final Id HIT_GROUND = Id.minecraft("item.trident.hit_ground");

  private final Map<UUID, Id> axeTypes = new ConcurrentHashMap<>();
  private final Map<UUID, Boolean> pending = new ConcurrentHashMap<>();
  private final AxeSmash smasher = new AxeSmash(this, (PlayerRef player, List<LivingRef> hits) -> {
    for (LivingRef victim : hits) {
      AxesKit.addSunder(player, victim, 1);
    }
  });
  private Subscription hits = Subscription.NONE;
  private Subscription throwsSeen = Subscription.NONE;

  public EchoThrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wooden_axe"));
    requires(ChronosTemporalEcho.ID);
    requires(Worldsplitter.ID);
  }

  /** The first strike of one throw: who took it, the damage it dealt and the axe's type. */
  private record Strike(LivingRef victim, double damage) {
  }

  @Override
  protected void onRuntimeActivated() {
    throwsSeen = Worldsplitter.onThrown(getId(), (PlayerRef player, UUID axe, Vec3 direction,
                                                  int slot) -> axeTypes.put(player.uuid(), thrownType(player, axe)));
    hits = Worldsplitter.onHit((PlayerRef owner, LivingRef target, Worldsplitter.Phase phase, boolean killed) -> {
      if (phase != Worldsplitter.Phase.OUTBOUND || getActiveLevel(owner) <= 0 || !AuraKit.echoes(owner)
          || pending.putIfAbsent(owner.uuid(), Boolean.TRUE) != null) {
        return;
      }
      Worldsplitter worldsplitter = owned(Worldsplitter.ID, Worldsplitter.class);
      Id axe = axeTypes.getOrDefault(owner.uuid(), owner.inventory().mainHand().type());
      double damage = worldsplitter == null ? 0D : AxeThrow.meleeBaseDamage(axe)
          * worldsplitter.getDamageMultiplier(worldsplitter.getActiveLevel(owner));
      if (!fire(owner, target, target.location(), Mutations.farmed(owner, target), new Strike(target, damage))) {
        pending.remove(owner.uuid());
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    PlayerRef player = use.player();
    if (strike == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    Loc last = strike.victim().location();
    if (!AdaptApi.scheduler().runEntity(strike.victim(), () -> echo(player, strike, level, strike.victim().location()),
        getConfig().delayTicks, () -> echo(player, strike, level, last))) {
      pending.remove(player.uuid());
    }
    return Outcome.QUIET;
  }

  private void echo(PlayerRef player, Strike strike, int level, Loc spot) {
    pending.remove(player.uuid());
    if (!player.isOnline() || getActiveLevel(player) <= 0) {
      return;
    }
    Worldsplitter worldsplitter = owned(Worldsplitter.ID, Worldsplitter.class);
    LivingRef victim = strike.victim();
    double share = byLevel(getConfig().shareByLevel, level);
    if (victim.isValid() && !victim.isDead() && strike.damage() > 0D && TargetRules.harmable(this, player, victim)) {
      AbilityDamage.deal(victim, strike.damage() * share, player);
      AxesKit.addSunder(player, victim, 1);
    }
    draw(player, spot);
    if (worldsplitter == null) {
      return;
    }
    int axesLevel = Math.max(1, worldsplitter.getActiveLevel(player));
    double smashShare = byLevel(getConfig().smashShareByLevel, level);
    double damage = worldsplitter.getSmashDamage(axesLevel) * smashShare;
    smasher.applyImpact(player, spot, worldsplitter.getSmashRadius(axesLevel), damage,
        damage * getConfig().edgeDamageRatio, getConfig().smashForce, false, (LivingRef target) -> true, null);
  }

  private void draw(PlayerRef player, Loc spot) {
    Loc fall = spot.add(0D, 0.1D, 0D);
    cue(fall, new FxCue(CUE, FxArgs.builder().number("radius", getConfig().cueRadius).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.dust(SkillMaterial.CHRONOS_AMETHYST, 0.9F), 14, 1.2D, 0.1D, 1.2D, 0.2D, 0D)
        .particle(Particles.ENCHANT, 8, 0.4D, 0.6D, 0.4D, 0.2D, 0.02D)
        .sound(HIT_GROUND, 0.4F, 1.4F)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_HIT, 0.7F, 1.2F));
    ChronosCues.packCard(this, fall, player, PackLook.RIPPLE, SkillMaterial.CHRONOS_AMETHYST, getConfig().cueRadius * 2D,
        Quat.IDENTITY, 8);
  }

  private static @Nullable Id thrownType(PlayerRef player, UUID axe) {
    for (EntityRef entity : player.world().nearbyEntities(player.location().position(), 6D, 6D, 6D)) {
      if (entity.uuid().equals(axe) && entity instanceof ProjectileRef ball && ball.item() != null) {
        return ball.item().type();
      }
    }
    return player.inventory().mainHand().type();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    axeTypes.remove(e.player().uuid());
    pending.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    hits.cancel();
    throwsSeen.cancel();
    axeTypes.clear();
    pending.clear();
    super.unregister();
  }

  @ConfigDescription("A second after a Worldsplitter throw strikes, its afterimage repeats the hit and the ground smash where the victim now stands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the direct throw hit the echo repeats at levels 1, 2 and 3.", impact = "Higher values make the echo hit harder.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of Worldsplitter's ground smash damage the echo repeats at levels 1, 2 and 3.", impact = "Higher values make the echo smash harder.")
    double[] smashShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Ticks between the throw's first strike and its echo.", impact = "Higher values give the victims longer to move.")
    int delayTicks = 20;
    @ConfigDoc(value = "Share of the echo smash's damage that lands at its outer edge.", impact = "Higher values keep the echo smash strong toward its rim.")
    double edgeDamageRatio = 0.4D;
    @ConfigDoc(value = "Knockback force of the echo smash.", impact = "Higher values push creatures farther.")
    double smashForce = 1D;
    @ConfigDoc(value = "Radius of the afterimage's dust ring, in blocks.", impact = "Higher values draw a wider ring.")
    double cueRadius = 2.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
