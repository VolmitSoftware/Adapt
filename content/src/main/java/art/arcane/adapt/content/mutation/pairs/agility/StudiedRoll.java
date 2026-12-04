package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Agility leading Enchanting, second ability: a roll from a long fall in enchanted boots mends them, the fall's force
 * worked back into the runes.
 */
public final class StudiedRoll extends PairAbility<StudiedRoll.Config> {
  private static final Id CUE_MEND = Id.adapt("agility/studied_roll");
  private final AgilityMoves.RollSpotter rolls = new AgilityMoves.RollSpotter();

  public StudiedRoll(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("diamond_boots"));
    requires(Untouchable.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().mendByLevel, level)), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0
        && player.fallDistance() >= getConfig().longFallBlocks && enchantedBoots(player) != null) {
      rolls.before(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player && rolls.rolled(e) >= 0D) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ItemRef boots = enchantedBoots(player);
    if (boots == null || boots.damage() <= 0) {
      return Outcome.MISSED;
    }
    boots.setDamage(Math.max(0, boots.damage() - byLevel(getConfig().mendByLevel, use.level())));
    player.inventory().setArmor(EquipmentSlot.FEET, boots);
    cue(player.location(), AgilityMoves.cue(CUE_MEND, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      MotionRigs.gust(this, player.location(), 0.2D, 1.0D, 9, Rgb.of(0xC8F07A), FxKind.AESTHETIC, player);
      fx.sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6F, 1.2F);
    });
    return Outcome.INSTANT;
  }

  private static ItemRef enchantedBoots(PlayerRef player) {
    ItemRef boots = player.inventory().armor(EquipmentSlot.FEET);
    return boots == null || boots.isEmpty() || boots.enchantments().isEmpty() ? null : boots;
  }

  @ConfigDescription("A roll from a long fall in enchanted boots mends them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Durability mended by one roll at levels 1, 2 and 3.", impact = "Higher values keep boots in better repair.")
    int[] mendByLevel = {10, 20, 30};
    @ConfigDoc(value = "Least fall, in blocks, that mends the boots.", impact = "Higher values need longer drops.")
    double longFallBlocks = 8D;
  }
}
