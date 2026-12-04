package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Enchanting, third ability: at top speed, Charge Lance raises your spear's Sharpness and Impaling. */
public final class RunningEdge extends PairAbility<RunningEdge.Config> {
  private static final Id CUE_RUNES = Id.adapt("kinetics/running_edge");
  private static final Id LAYER_GLINT = LayerLook.declare(Id.adapt("kinetics/edge_glint"), LayerLook.item(LayerLook.Anchor.HAND));
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id IMPALING = Id.minecraft("impaling");
  private final Map<UUID, KineticsKit.Run> runs = playerState();

  public RunningEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
    requires(KineticsChargeLance.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().scaleByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (getActiveLevel(p) > 0) {
      KineticsKit.track(runs, e);
      if (p.ticksLived() % 10 == 0 && LayerPort.current().available() && ItemKinds.isSpear(p.inventory().mainHand())
          && KineticsKit.speed(runs, p) >= getConfig().topSpeed) {
        LayerPort.current().show(p, LayerSpec.of(LAYER_GLINT).item(p.inventory().mainHand()).forTicks(12));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runs.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat != null && KineticsKit.learned(KineticsChargeLance.ID, combat.attacker()) > 0
        && KineticsKit.speed(runs, combat.attacker()) >= getConfig().topSpeed && enchantDamage(combat.mainHand()) > 0D) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    double base = e == null ? 0D : enchantDamage(use.player().inventory().mainHand());
    if (base <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + (base * (byLevel(getConfig().scaleByLevel, use.level()) - 1D)));
    cue(e.entity().location().add(0D, e.entity().height() * 0.5D, 0D), KineticsKit.cue(CUE_RUNES, this), FxPriority.COMBAT,
        FxKind.AESTHETIC, use.player(), (FxEmitter fx) -> { });
    return Outcome.INSTANT;
  }

  /** Vanilla's extra damage from the spear's Sharpness and Impaling. */
  static double enchantDamage(ItemRef spear) {
    int sharpness = spear == null ? 0 : spear.enchantmentLevel(SHARPNESS);
    int impaling = spear == null ? 0 : spear.enchantmentLevel(IMPALING);
    return (sharpness > 0 ? 0.5D + (0.5D * sharpness) : 0D) + (impaling * 2.5D);
  }

  @ConfigDescription("Charge Lance's speed bonus also raises the Sharpness and Impaling on your spear while you are at top speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as strong the spear's enchantments hit at top speed at levels 1, 2 and 3.", impact = "Higher values make enchanted charges hit harder.")
    double[] scaleByLevel = {1.25D, 1.5D, 1.75D};
    @ConfigDoc(value = "Run speed that counts as top speed, in blocks per tick.", impact = "Higher values need a faster run.")
    double topSpeed = 0.26D;
  }
}
