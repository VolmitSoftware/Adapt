package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSecondWind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;

/**
 * Unarmed leading Enchanting, second ability: a Sucker Punch kill on a mob in enchanted gear drops Arcane Siphon's
 * experience for that gear again.
 */
public final class KnockoutLore extends PairAbility<KnockoutLore.Config> {
  private static final int FLY_TICKS = 14;

  private static final List<EquipmentSlot> GEAR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET, EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND);

  public KnockoutLore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().siphonTimesByLevel, level), 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef player = victim instanceof PlayerRef ? null : UnarmedSecondWind.directPlayerKiller(e);
    if (player != null && UnarmedKit.sprintPunch(player) && getActiveLevel(player) > 0 && enchantments(victim) > 0) {
      fire(player, victim, victim.location(), Mutations.farmed(player, victim), victim);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = context(LivingRef.class);
    int enchantments = victim == null ? 0 : enchantments(victim);
    if (enchantments <= 0) {
      return Outcome.MISSED;
    }
    int experience = (int) Math.round(enchantments * getConfig().xpPerEnchant
        * byLevel(getConfig().siphonTimesByLevel, use.level()));
    PlayerRef player = use.player();
    Loc gear = victim.location().add(0D, victim.height() * 0.6D, 0D);
    if (FlyInPort.current().flyExperience(experience, gear, player, new FlyInSpec(Math.min(6, enchantments), FLY_TICKS,
        0.9D, null))) {
      AdaptApi.scheduler().runEntity(player, () -> player.world().spawnExperience(player.location().position(), experience),
          FLY_TICKS);
    } else {
      player.world().spawnExperience(player.location().position(), experience);
    }
    cue(victim.location(), new FxCue(UnarmedDeclarations.cue("lore_glyphs"), FxArgs.builder()
            .number("count", Math.min(16, enchantments * 2)).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
        });
    return Outcome.INSTANT;
  }

  /** The enchantments on what {@code victim} wears and holds. */
  static int enchantments(LivingRef victim) {
    int count = 0;
    for (EquipmentSlot slot : GEAR) {
      ItemRef item = victim.equipment(slot);
      if (item != null && !item.isEmpty()) {
        count += item.enchantments().size();
      }
    }
    return count;
  }

  @ConfigDescription("A Sucker Punch kill on a mob in enchanted gear drops Arcane Siphon's experience for it again.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times Arcane Siphon's experience drops at levels 1, 2 and 3.", impact = "Higher values pay more per kill.")
    double[] siphonTimesByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Experience per enchantment, as Arcane Siphon pays it.", impact = "Match it to Arcane Siphon's bonus per enchantment.")
    double xpPerEnchant = 12D;
  }
}
