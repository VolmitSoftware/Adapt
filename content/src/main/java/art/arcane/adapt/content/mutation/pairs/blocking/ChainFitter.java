package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Blocking leading Crafting, third ability: every chain armor piece you wear cuts the wear blocked hits put on your shield. */
public final class ChainFitter extends PairAbility<ChainFitter.Config> {
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
  private static final Set<Id> CHAIN = Set.of(Id.minecraft("chainmail_helmet"), Id.minecraft("chainmail_chestplate"),
      Id.minecraft("chainmail_leggings"), Id.minecraft("chainmail_boots"));

  public ChainFitter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().cutPerPieceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef p = e.player();
    if (ShieldWear.shieldWear(e) && getActiveLevel(p) > 0 && pieces(p) > 0) {
      fire(p, null, p.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemDamageEvent e = context(PlayerItemDamageEvent.class);
    int pieces = pieces(use.player());
    if (e == null || pieces <= 0) {
      return Outcome.MISSED;
    }
    double kept = e.damage() * (1D - Math.min(1D, pieces * byLevel(getConfig().cutPerPieceByLevel, use.level())));
    int whole = (int) Math.floor(kept);
    int wear = whole + (ThreadLocalRandom.current().nextDouble() < kept - whole ? 1 : 0);
    if (wear >= e.damage()) {
      return Outcome.MISSED;
    }
    e.setDamage(wear);
    GuardFx.accent(this, use.player(), BlockingDeclarations.CUE_CHAIN_LINKS, GuardFx.args("pieces", pieces), use.player());
    return Outcome.INSTANT;
  }

  private static int pieces(PlayerRef p) {
    int pieces = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = p.equipment(slot);
      pieces += piece != null && CHAIN.contains(piece.type()) ? 1 : 0;
    }
    return pieces;
  }

  @ConfigDescription("Each chain armor piece you wear cuts the durability your shield loses to blocked hits.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shield wear cut per chain piece worn at levels 1, 2 and 3.", impact = "Higher values make the shield last longer.")
    double[] cutPerPieceByLevel = {0.05D, 0.08D, 0.1D};
  }
}
