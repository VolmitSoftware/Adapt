package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/**
 * Rift leading Axes, first ability: with an axe in hand, a pearl or blink landing hits like Axe Ground Smash and leaves
 * a Sunder stack on everything it hits.
 */
public final class SplittingArrival extends PairAbility<SplittingArrival.Config> {
  private static final Id CUE = Id.adapt("rift/splitting_arrival");

  private final AxeSunderMarks marks = new AxeSunderMarks(this, Id.of("adapt", "rift-splitting-arrival"),
      (LivingRef target) -> { }, (PlayerRef attacker) -> { });
  private final AxeSmash smash = new AxeSmash(this, this::sunder);

  public SplittingArrival(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void unregister() {
    marks.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 1), 1);
    statLore(v, Format.f(smashDamage(level), 1), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !RiftArrivals.blinkedOrPearled(e)
        || !ItemKinds.isAxe(player.inventory().mainHand())) {
      return;
    }
    RiftArrivals.afterArrival(e, (RiftArrivals.Arrival arrival) -> fire(player, null, player.location(), false));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!ItemKinds.isAxe(player.inventory().mainHand())) {
      return Outcome.MISSED;
    }
    Loc at = player.location();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    if (AxeSmash.collectCandidates(this, player, at, radius, false).isEmpty()) {
      return Outcome.MISSED;
    }
    double damage = smashDamage(use.level());
    if (ShockPort.current().available()) {
      ShockPort.current().shock(at, new ShockSpec(radius, getConfig().force, 6, player));
    }
    smash.smash(player, at, radius, damage, damage * getConfig().edgeShare, getConfig().force, false);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(at, new FxCue(CUE, RiftCues.radius(radius)), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> {
          cueFx.burst(Particles.REVERSE_PORTAL, 12, 0.5D).sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.5F, 0.6F);
          RiftCues.crackRig(this, at, player, radius, 6, 30);
        });
    return Outcome.INSTANT;
  }

  private void sunder(PlayerRef player, List<LivingRef> hits) {
    for (LivingRef target : hits) {
      AdaptApi.scheduler().runEntity(target, () -> marks.apply(player, target, 1, getConfig().sunderArmor,
          getConfig().sunderToughnessRatio, getConfig().sunderTicks));
      RiftFidelity.layer(target, RiftFidelity.SUNDER_LAYER, 1, null, getConfig().sunderTicks);
    }
  }

  private double smashDamage(int level) {
    return getConfig().smashDamage * byLevel(getConfig().damageShareByLevel, level);
  }

  @ConfigDescription("With an axe in hand, a pearl or blink landing smashes the ground and sunders what it hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Smash radius in blocks at levels 1, 2 and 3.", impact = "Higher values hit mobs farther away.")
    double[] radiusByLevel = {2.5D, 3D, 4D};
    @ConfigDoc(value = "Full Axe Ground Smash damage at its center.", impact = "Higher values make every level hit harder.")
    double smashDamage = 8D;
    @ConfigDoc(value = "Share of the full smash damage dealt at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of the center damage still dealt at the edge of the smash.", impact = "Higher values hurt distant mobs more.")
    double edgeShare = 0.5D;
    @ConfigDoc(value = "Speed the smash launches mobs with at its center.", impact = "Higher values launch mobs farther.")
    double force = 0.9D;
    @ConfigDoc(value = "Armor removed by the Sunder stack.", impact = "Higher values strip more armor.")
    double sunderArmor = 2.25D;
    @ConfigDoc(value = "Share of the stack's armor shred also taken from armor toughness.", impact = "Higher values bite harder on heavy armor.")
    double sunderToughnessRatio = 0.5D;
    @ConfigDoc(value = "Ticks the Sunder stack lasts.", impact = "Higher values keep armor down longer.")
    int sunderTicks = 120;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
