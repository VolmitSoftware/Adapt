package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneWet;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Map;
import java.util.UUID;

/** Axes leading Seaborne, first ability: a thrown axe flies back like a Loyalty trident, and calls lightning in rain. */
public final class TideboundAxe extends PairAbility<TideboundAxe.Config> {
  private static final Id TRIDENT_RETURN = Id.minecraft("item.trident.return");
  private static final Id SPLASH = Id.minecraft("entity.generic.splash");
  private final Map<UUID, Long> bolts = playerState();

  public TideboundAxe(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_shard"));
    requires(Worldsplitter.ID);
    AxesKit.onImpact(Id.adapt("axes/pair/tidebound_axe"), this::impact);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().wetSpeedByLevel, level), 2), 1);
    statLore(v, onOff(level >= getConfig().lightningLevel), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    AxesKit.Impact impact = AxesKit.impact(e);
    if (impact != null) {
      impact(impact);
    }
  }

  private void impact(AxesKit.Impact impact) {
    PlayerRef player = impact.thrower();
    if (getActiveLevel(player) <= 0 || !player.world().uid().equals(impact.at().world().uid())) {
      return;
    }
    LivingRef struck = impact.hitEntity() instanceof LivingRef living && canDamageTarget(player, living) ? living : null;
    fire(player, struck, impact.at(), false, impact);
  }

  @Override
  public Outcome run(BlockUse use) {
    AxesKit.Impact e = context(AxesKit.Impact.class);
    Loc impact = use.at();
    PlayerRef player = use.player();
    Id held = e == null || impact == null ? null : AxesKit.hold(player, e.axe());
    if (held == null) {
      return Outcome.MISSED;
    }
    double speed = getConfig().returnSpeed * (SeaborneWet.isWet(player) ? byLevel(getConfig().wetSpeedByLevel, use.level()) : 1D);
    int ticks = (int) Math.max(1L, Math.min(getConfig().maxReturnTicks,
        Math.round(Math.ceil(impact.distance(player.location()) / Math.max(0.1D, speed)))));
    if (!AdaptApi.scheduler().runEntity(player, () -> AxesKit.deliver(player, held), ticks)) {
      AxesKit.deliver(player, held);
    }
    if (e.flying() != null) {
      AxeThrow.returnIn(e.axe(), ticks);
      AxesKit.cue(this, e.flying().entity(), AxesDeclarations.CUE_TIDEBOUND_RETURN,
          FxArgs.builder().integer("ticks", ticks).build(), FxPriority.TRAIL, player, () -> {
          });
    } else {
      ItemRef axe = e.entity() instanceof ProjectileRef ball ? ball.item() : null;
      boolean flown = axe != null && !axe.isEmpty()
          && FlyInPort.current().fly(axe, impact, player, new FlyInSpec(1, ticks, 0.6D, null));
      Fx.cue(this, impact, new FxCue(AxesDeclarations.CUE_TIDEBOUND_RETURN, FxArgs.builder()
          .vector("to", player.location().add(0D, AxesKit.RETURN_HEIGHT, 0D).position()).integer("ticks", ticks).build()),
          FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          });
      // The cue draws the foam behind the axe and plays the arrival sounds, but not the axe itself.
      AxesKit.returnArc(this, player, Looks.drawn(FxKind.AESTHETIC) ? axe : null, impact, ticks, GearRigs.audience(flown), () -> {
        AxesKit.plainSound(this, player.location(), player, TRIDENT_RETURN, 0.7F, 1.2F);
        AxesKit.plainSound(this, player.location(), player, SPLASH, 0.2F, 1.6F);
      });
    }
    if (use.level() >= getConfig().lightningLevel) {
      storm(player, impact, use.target());
    }
    return Outcome.INSTANT;
  }

  private void storm(PlayerRef player, Loc impact, LivingRef target) {
    WorldRef world = impact.world();
    SeaborneStormStrike storm = owned(SeaborneStormStrike.ID, SeaborneStormStrike.class);
    int stormLevel = AxesKit.level(player, storm);
    int level = getActiveLevel(player);
    long tick = AdaptApi.clock().tick();
    if (level <= 0 || !world.hasStorm() || !world.isRainingAt(impact.blockX(), impact.blockY(), impact.blockZ())
        || tick < bolts.getOrDefault(player.uuid(), Long.MIN_VALUE)) {
      return;
    }
    int delay = byLevel(getConfig().boltTicks, level);
    bolts.put(player.uuid(), tick + (SeaborneWet.isWet(player) ? delay / 2 : delay));
    world.strikeLightningEffect(impact.position());
    double damage = storm != null && stormLevel > 0 ? storm.getDamage(stormLevel, world.isThundering())
        : byLevel(getConfig().boltDamage, level);
    if (target != null && admitted(player, target)) {
      AdaptApi.scheduler().runEntity(target, () -> {
        if (admitted(player, target)) {
          AbilityDamage.deal(target, damage, player);
        }
      });
    }
    for (LivingRef other : AxesKit.around(player, impact, getConfig().boltRadius)) {
      if ((target == null || !other.uuid().equals(target.uuid())) && !(other instanceof PlayerRef) && admitted(player, other)) {
        AbilityDamage.deal(other, damage * 0.5D, player);
        AxesKit.addSunder(player, other, 1);
      }
    }
  }

  private boolean admitted(PlayerRef player, LivingRef target) {
    return player.isOnline() && target.isValid() && !target.isDead() && player.location().sameWorld(target.location())
        && (target instanceof PlayerRef || !TargetRules.claimed(target)) && TargetRules.harmable(this, player, target)
        && getActiveDamageLevel(player, target) > 0 && !Mutations.farmed(player, target);
  }

  @ConfigDescription("A thrown axe flies back to your hand after it hits, faster while you are wet, and calls lightning in rain.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Return speed of the axe in blocks per tick while dry.", impact = "Higher values bring the axe back sooner.")
    double returnSpeed = 1.2D;
    @ConfigDoc(value = "Return speed multiplier while you are wet at levels 1, 2 and 3.", impact = "Higher values bring the axe back sooner in water or rain.")
    double[] wetSpeedByLevel = {1.25D, 1.5D, 2D};
    @ConfigDoc(value = "Most ticks a return may take, however far the axe flew.", impact = "Lower values cap the wait for long throws.")
    long maxReturnTicks = 40L;
    @ConfigDoc(value = "Level from which Storm Strike calls lightning where the axe lands in rain.", impact = "Lower values unlock the lightning sooner.")
    int lightningLevel = 1;
    @ConfigDoc(value = "Lightning damage without Storm Strike at each level.", impact = "Higher values make rain more dangerous.")
    double[] boltDamage = {6D, 8D, 10D};
    @ConfigDoc(value = "Distance from the impact that catches nearby creatures.", impact = "Higher values spread the strike farther.")
    double boltRadius = 2D;
    @ConfigDoc(value = "Ticks between bolts, halved when wet.", impact = "Higher values space bolts farther apart.")
    int[] boltTicks = {240, 180, 120};
  }
}
