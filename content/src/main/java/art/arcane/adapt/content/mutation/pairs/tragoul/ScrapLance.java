package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingDeconstruction;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * TragOul leading Crafting, first ability: a kill on a mob that carried a weapon or armor piece fires that piece as a
 * Corpse Lance for more damage, and from level 2 it breaks into Deconstruction's materials where it lands.
 */
public final class ScrapLance extends LanceAbility<ScrapLance.Config> {
  private static final EquipmentSlot[] SCRAP_SLOTS = {EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND,
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

  private static final double THROW_SPEED = 1.2D;

  public ScrapLance(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_sword"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, onOff(level >= getConfig().salvageLevel), 2);
  }

  @Override
  protected boolean accepts(PlayerRef player, EntityDeathEvent death) {
    return scrap(death.entity()) != null;
  }

  @Override
  protected double damage(PlayerRef player, int level, EntityDeathEvent death, double base) {
    return base * (1D + byLevel(getConfig().bonusByLevel, level));
  }

  @Override
  protected void launch(PlayerRef player, int level, EntityDeathEvent death, Loc from, LivingRef target, double damage) {
    ItemRef piece = scrap(death.entity());
    if (piece != null && throwPiece(player, level, death, from, target, damage, piece.copyWithAmount(1))) {
      return;
    }
    if (piece != null) {
      ItemDisplayRef display = from.world().spawnItemDisplay(from, piece.copyWithAmount(1), (ItemDisplayRef shown) -> {
      });
      if (display != null) {
        AdaptApi.scheduler().runAt(from, display::remove, DELAY_TICKS);
      }
    }
    super.launch(player, level, death, from, target, damage);
  }

  /**
   * The piece flies as a real thrown item with spin and collision and strikes the target on contact; false where
   * thrown items do not exist.
   */
  private boolean throwPiece(PlayerRef player, int level, EntityDeathEvent death, Loc from, LivingRef target,
                             double damage, ItemRef piece) {
    ThrownPort thrown = ThrownPort.current();
    if (!thrown.available()) {
      return false;
    }
    UUID targetId = target.uuid();
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM)
        .spin(32D)
        .gravity(0.01D)
        .lifetimeTicks(60)
        .onHit((ThrownHit hit) -> {
          if (hit.entity() != null && targetId.equals(hit.entity().uuid())) {
            AdaptApi.scheduler().runEntity(target, () -> strike(player, level, death, target, damage));
          }
          hit.thrown().remove();
        })
        .build();
    Vec3 to = target.location().add(0D, target.height() * 0.5D, 0D).position();
    Vec3 direction = to.subtract(from.position());
    Vec3 velocity = direction.lengthSquared() < 1.0E-6D ? Vec3.UP : direction.normalize().multiply(THROW_SPEED);
    return thrown.throwItem(player, piece, from, velocity, spec).isPresent();
  }

  @Override
  protected void landed(PlayerRef player, int level, EntityDeathEvent death, LivingRef target, boolean killed) {
    ItemRef piece = scrap(death.entity());
    CraftingDeconstruction deconstruction = PairAbility.owned(CraftingDeconstruction.ID, CraftingDeconstruction.class);
    if (level < getConfig().salvageLevel || piece == null || deconstruction == null || !deconstruction.isEnabled()) {
      return;
    }
    Loc at = target.location();
    for (ItemRef material : deconstruction.getDeconstructionOfferings(piece.copyWithAmount(1))) {
      if (material != null && !material.isEmpty()) {
        at.world().dropItemNaturally(at.position(), material);
      }
    }
  }

  /** The first weapon or armor piece the mob carried, or null. */
  private static @Nullable ItemRef scrap(LivingRef corpse) {
    for (EquipmentSlot slot : SCRAP_SLOTS) {
      ItemRef item = corpse.equipment(slot);
      if (item != null && !item.isEmpty() && item.maxDamage() > 0) {
        return item;
      }
    }
    return null;
  }

  @ConfigDescription("A kill fires the dead mob's weapon or armor as a lance for more damage, salvaged where it lands from level 2.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra lance damage over Corpse Lances at levels 1, 2 and 3.", impact = "Higher values make scrap lances hit harder.")
    double[] bonusByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Lowest level at which the scrap breaks into Deconstruction's materials where it lands.", impact = "Lower values bring the salvage sooner.")
    int salvageLevel = 2;

    public Config() {
      cooldownMillisByLevel = chainSpacing();
    }
  }
}
