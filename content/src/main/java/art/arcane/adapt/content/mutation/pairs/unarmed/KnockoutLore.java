package art.arcane.adapt.content.mutation.pairs.unarmed;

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

import java.util.List;

/** Unarmed leading Enchanting, second ability: a bare-hand kill mends each enchanted armor piece the player wears. */
public final class KnockoutLore extends PairAbility<KnockoutLore.Config> {
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);

  public KnockoutLore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().repairByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef player = victim instanceof PlayerRef ? null : UnarmedSecondWind.directPlayerKiller(e);
    if (player != null && getActiveLevel(player) > 0 && UnarmedKit.bareHanded(player) && worn(player) > 0) {
      fire(player, victim, victim.location(), Mutations.farmed(player, victim), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int repair = byLevel(getConfig().repairByLevel, use.level());
    int mended = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = player.inventory().armor(slot);
      if (mendable(piece)) {
        ItemRef fixed = piece.copy();
        fixed.setDamage(Math.max(0, piece.damage() - repair));
        player.inventory().setArmor(slot, fixed);
        mended++;
      }
    }
    if (mended == 0) {
      return Outcome.MISSED;
    }
    EntityDeathEvent death = context(EntityDeathEvent.class);
    cue(death == null ? player.location() : death.entity().location(), new FxCue(UnarmedDeclarations.cue("lore_glyphs"),
            FxArgs.builder().number("count", mended * 2).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
        });
    return Outcome.INSTANT;
  }

  /** The worn armor pieces a kill would mend now. */
  private static int worn(PlayerRef player) {
    int count = 0;
    for (EquipmentSlot slot : ARMOR) {
      if (mendable(player.inventory().armor(slot))) {
        count++;
      }
    }
    return count;
  }

  private static boolean mendable(ItemRef piece) {
    return piece != null && !piece.isEmpty() && piece.maxDamage() > 0 && piece.damage() > 0
        && !piece.enchantments().isEmpty();
  }

  @ConfigDescription("A bare-hand kill mends each enchanted armor piece you wear.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability each enchanted armor piece mends per kill at levels 1, 2 and 3.", impact = "Higher values mend more per kill.")
    int[] repairByLevel = {4, 8, 12};
  }
}
