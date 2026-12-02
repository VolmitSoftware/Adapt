package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.UUID;

/** Kinetics leading Agility, third ability: Armor-Up's armor adds knockback resistance with a mace or spear held. */
public final class BracedSprint extends PairAbility<BracedSprint.Config> {
  private static final Id LAYER_IRON = LayerLook.declare(Id.adapt("kinetics/iron_plates"), LayerLook.tint(Id.minecraft("iron_block"), 0xCCE0E0E0));
  private static final Rgb IRON = new Rgb(168, 172, 178);
  private static final String SLOT = "braced-sprint";
  private static final int CHECK_TICKS = 10;
  private final Map<UUID, Double> applied = playerState();

  public BracedSprint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().perArmorByLevel, level), 2), 1);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 2), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (p.ticksLived() % CHECK_TICKS == 0) {
      refresh(p);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    PlayerRef p = e.player();
    AdaptApi.scheduler().runEntity(p, () -> refresh(p), 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    applied.remove(e.player().uuid());
  }

  void refresh(PlayerRef p) {
    int level = getActiveLevel(p);
    double value = level > 0 && KineticsKit.holdsMaceOrSpear(p) ? resistance(p, level) : 0D;
    Double current = applied.get(p.uuid());
    if (value <= 0D) {
      if (current != null) {
        applied.remove(p.uuid());
        AdaptAttributeService.get().remove(p, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE);
        LayerPort.current().hide(p, LAYER_IRON);
      }
      return;
    }
    if (current == null) {
      fire(p, null, p.location(), false, value);
    } else if (Math.abs(current - value) > 1.0E-6D) {
      apply(p, value);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Double value = context(Double.class);
    if (value == null || value <= 0D) {
      return Outcome.MISSED;
    }
    apply(use.player(), value);
    return Outcome.INSTANT;
  }

  private void apply(PlayerRef p, double value) {
    applied.put(p.uuid(), value);
    if (LayerPort.current().available()) {
      LayerPort.current().show(p, LayerSpec.of(LAYER_IRON).tint(IRON).value((int) Math.round(value * 100D)));
    }
    AdaptAttributeService.get().apply(p, getId().toString(), SLOT, Attributes.KNOCKBACK_RESISTANCE, value,
        AttributeOperation.ADD_VALUE);
  }

  private double resistance(PlayerRef p, int level) {
    Id key = AdaptAttributeService.get().modifierKey(AgilityArmorUp.ID.toString(), "plating");
    AttributeMod plating = p.hasAttribute(Attributes.ARMOR) ? p.modifier(Attributes.ARMOR, key) : null;
    if (plating == null || plating.amount() <= 0D) {
      return 0D;
    }
    return Math.min(byLevel(getConfig().capByLevel, level), plating.amount() * byLevel(getConfig().perArmorByLevel, level));
  }

  @ConfigDescription("Armor-Up's armor adds knockback resistance while a mace or spear is in your hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Knockback resistance per point of Armor-Up armor at levels 1, 2 and 3.", impact = "Higher values steady you sooner in a sprint.")
    double[] perArmorByLevel = {0.03D, 0.04D, 0.05D};
    @ConfigDoc(value = "Most knockback resistance this gives at levels 1, 2 and 3.", impact = "Higher values let a long sprint make you hard to move.")
    double[] capByLevel = {0.3D, 0.45D, 0.6D};
  }
}
