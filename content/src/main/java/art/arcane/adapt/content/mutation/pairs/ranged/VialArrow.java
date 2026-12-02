package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Ranged leading Brewing, first ability: with a splash or lingering potion in the off hand, fully drawn arrows carry it
 * and break it where they land, at part of its strength; one potion lasts a few shots. A lingering potion bursts as a
 * splash, since the arrow cannot leave a cloud.
 */
public final class VialArrow extends PairAbility<VialArrow.Config> {
  private static final ProjectileMemo<Dose> DOSES = ProjectileMemo.create();
  private final Map<UUID, Charge> charges = playerState();

  public VialArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().shotsPerPotionByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().strengthByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || !ArrowShots.fullDraw(e) || getActiveLevel(player) <= 0 || potion(player.inventory().offHand()) == null) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    Dose dose = DOSES.get(e.projectile());
    PlayerRef player = dose == null || e.isCancelled() ? null : ArrowShots.owner(e.projectile(), getConfig().projectiles);
    if (player == null) {
      return;
    }
    DOSES.remove(e.projectile());
    Loc at = e.projectile().location();
    if (!dose.lingering() || !PotionDoses.linger(this, player, at, dose.effects(), getConfig().splashRadius,
        dose.strength(), getConfig().lingerTicks)) {
      PotionDoses.splash(this, player, at, dose.effects(), getConfig().splashRadius, dose.strength());
    }
    cue(at, new FxCue(RangedPairCues.VIAL_ARROW, FxArgs.builder().number("radius", getConfig().splashRadius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.WITCH, 12, 1D));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    charges.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    PlayerRef player = use.player();
    ItemRef held = player.inventory().offHand();
    PotionContents contents = potion(held);
    if (shot == null || contents == null) {
      return Outcome.MISSED;
    }
    ItemRef vial = held.copyWithAmount(1);
    boolean lingering = ArrowShots.holds(held, Potions.Type.LINGERING.material());
    Charge charge = charges.get(player.uuid());
    if (charge == null || charge.left() <= 0 || !charge.contents().equals(contents)) {
      if (player.gameMode() != GameMode.CREATIVE) {
        held.setAmount(held.amount() - 1);
        player.inventory().setOffHand(held.amount() <= 0 ? AdaptApi.platform().host().items().empty() : held);
      }
      charge = new Charge(contents, byLevel(getConfig().shotsPerPotionByLevel, use.level()));
    }
    charges.put(player.uuid(), new Charge(charge.contents(), charge.left() - 1));
    ProjectileRef arrow = ArrowShots.arrow(shot);
    DOSES.set(arrow, new Dose(PotionDoses.effects(contents), byLevel(getConfig().strengthByLevel, use.level()),
        lingering));
    ArrowShots.tip(arrow, vial);
    FxArgs.Builder vialArgs = FxArgs.builder().vector("direction", player.eyeLocation().direction());
    if (charge.contents().color() != null) {
      vialArgs.color("color", charge.contents().color());
    }
    cue(player.location(), new FxCue(RangedPairCues.VIAL_NOCK, vialArgs.build()), FxPriority.TRAIL, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> fallback.burst(Particles.WITCH, 4, 0.3D));
    return Outcome.INSTANT;
  }

  private static PotionContents potion(ItemRef item) {
    if (!ArrowShots.holds(item, Potions.Type.SPLASH.material()) && !ArrowShots.holds(item, Potions.Type.LINGERING.material())) {
      return null;
    }
    Optional<PotionContents> contents = item.potionContents();
    return contents.orElse(null);
  }

  private record Charge(PotionContents contents, int left) {
  }

  private record Dose(List<EffectInstance> effects, double strength, boolean lingering) {
  }

  @ConfigDescription("Fully drawn arrows carry the splash or lingering potion in your off hand and break it where they land.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Shots one potion lasts at levels 1, 2 and 3.", impact = "Higher values spend fewer potions.")
    int[] shotsPerPotionByLevel = {2, 3, 4};
    @ConfigDoc(value = "Share of the potion's strength each arrow's splash carries at levels 1, 2 and 3.", impact = "Higher values make each splash last longer.")
    double[] strengthByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Radius of an arrow's splash, in blocks.", impact = "Higher values reach more creatures around the impact.")
    double splashRadius = 4D;
    @ConfigDoc(value = "Ticks a lingering cloud stays where the arrow landed, where the server can leave one.", impact = "Higher values leave the cloud longer.")
    int lingerTicks = 200;
  }
}
