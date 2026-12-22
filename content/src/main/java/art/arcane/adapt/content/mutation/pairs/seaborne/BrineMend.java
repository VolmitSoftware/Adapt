package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneBrineSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Seaborne leading Enchanting, third ability: Brine Skin's healing in water also mends your Mending gear. */
public final class BrineMend extends PairAbility<BrineMend.Config> {
  private static final Id MENDING = Id.minecraft("mending");
  private static final ParticleSpec DRIP = ParticleSpec.of(Id.minecraft("dripping_water"));
  private static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND, EquipmentSlot.HEAD,
      EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);

  private final Map<UUID, Double> healed = playerState();

  public BrineMend(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(SeaborneBrineSkin.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().durabilityPerHeartByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityRegainHealthEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !player.isInWater() || e.amount() <= 0D
        || (e.reason() != EntityRegainHealthEvent.Reason.MAGIC_REGEN && e.reason() != EntityRegainHealthEvent.Reason.REGEN)
        || getActiveLevel(player) <= 0 || SeaborneKit.level(player, SeaborneBrineSkin.ID) <= 0) {
      return;
    }
    double gained = Math.min(e.amount(), player.maxHealth() - player.health());
    if (gained <= 0D) {
      return;
    }
    double total = healed.merge(player.uuid(), gained, Double::sum);
    if (total >= 2D) {
      healed.put(player.uuid(), total % 2D);
      fire(player, null, player.location(), false, (int) Math.min(10D, total / 2D));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Integer hearts = context(Integer.class);
    int repair = byLevel(getConfig().durabilityPerHeartByLevel, use.level()) * (hearts == null ? 1 : hearts);
    int mendedSlots = 0;
    for (EquipmentSlot slot : SLOTS) {
      ItemRef item = player.equipment(slot);
      if (item != null && !item.isEmpty() && !item.isUnbreakable() && item.damage() > 0 && repair > 0
          && item.enchantmentLevel(MENDING) > 0) {
        ItemRef mended = item.copy();
        mended.setDamage(Math.max(0, item.damage() - repair));
        player.setEquipment(slot, mended);
        double height = height(slot);
        Fx.cue(this, player, new FxCue(SeaborneDeclarations.Cues.BRINE_DROPS, FxArgs.builder().text("slot", slot.name()).build()),
            FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
                .particle(DRIP, 2, 0.3D, height, 0D, 0.05D, 0D)
                .particle(Particles.GLOW, 1, 0.3D, height, 0D, 0.05D, 0D));
        if (++mendedSlots >= byLevel(getConfig().slotsByLevel, use.level())) {
          break;
        }
      }
    }
    return mendedSlots == 0 ? Outcome.MISSED : Outcome.INSTANT;
  }

  /** Height over the feet where the item in {@code slot} sits. */
  static double height(EquipmentSlot slot) {
    return switch (slot) {
      case HEAD -> 1.75D;
      case CHEST -> 1.3D;
      case LEGS -> 0.8D;
      case FEET -> 0.15D;
      default -> 0.9D;
    };
  }

  @ConfigDescription("With Brine Skin, each heart you regenerate in water repairs Mending gear in both hands and, at higher ranks, your armor too.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Maximum pieces of worn Mending gear restored together.", impact = "Higher values cover both hands and all armor slots.")
    int[] slotsByLevel = {2, 4, 6};
    @ConfigDoc(value = "Durability mended per heart healed at levels 1, 2 and 3.", impact = "Higher values mend gear faster.")
    int[] durabilityPerHeartByLevel = {1, 3, 5};
  }
}
