package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** The burst of armour flakes a Sunder stack knocks off: the cue, and its block and pack tiers. */
public final class AxeShred {
  /** Share of a body's height where flakes leave, and how far toward the striker they start. */
  public static final double HEIGHT = 0.6D;
  public static final double REACH = 0.3D;
  private static final Vec3 FLAKE = new Vec3(0.12D, 0.12D, 0.06D);
  private static final int CLOSE_TICKS = 14;

  private AxeShred() {
  }

  /**
   * Sends {@code cue} for a hit that added {@code gained} stacks to {@code target}: flakes of its armour leave the side
   * facing {@code attacker}. Nothing for {@code gained} 0. {@code sound} adds the clink.
   */
  public static void cue(ContentComponent owner, Id cue, PlayerRef attacker, LivingRef target, int gained, boolean sound) {
    if (gained <= 0) {
      return;
    }
    Vec3 from = attacker.location().position();
    Loc at = struck(target, from);
    Id armor = armor(target);
    FxArgs.Builder args = FxArgs.builder().vector("from", from).integer("gained", gained).flag("sound", sound);
    if (armor != null) {
      args.id("armor", armor);
    }
    Vec3 out = toward(target, from);
    int count = 2 + Math.min(gained, 2);
    double drop = target.height() * HEIGHT;
    Fx.cue(owner, at, new FxCue(cue, args.build()), FxPriority.COMBAT, FxKind.FUNCTIONAL, attacker, (FxEmitter fallback) -> {
      fallback.particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.15D, 0.05D);
      if (sound) {
        fallback.sound(metal(armor) ? Id.minecraft("block.chain.break") : Id.minecraft("item.axe.strip"), 0.4F,
            metal(armor) ? 0.9F : 1.2F);
      }
      AxeShards.blocks(owner, attacker, at, out, flakeBlock(armor), count, FLAKE, 0.55D, drop, CLOSE_TICKS);
      AxeShards.pack(owner, attacker, at, out, PackLook.PLATE, flakeColour(armor), count, FLAKE, 0.55D, drop, 4, 4);
    });
  }

  /** Where flakes leave a body struck from {@code from}: its centre at 0.6 of its height, 0.3 toward the striker. */
  public static Loc struck(LivingRef target, Vec3 from) {
    return target.location().add(toward(target, from).multiply(REACH)).add(0D, target.height() * HEIGHT, 0D);
  }

  private static Vec3 toward(LivingRef target, Vec3 from) {
    Vec3 at = target.location().position();
    Vec3 out = new Vec3(from.x() - at.x(), 0D, from.z() - at.z());
    return out.lengthSquared() < 1.0E-6D ? Vec3.ZERO : out.normalize();
  }

  /** The item id of the chest piece {@code target} wears, else its first other armour piece, else null. */
  public static @Nullable Id armor(LivingRef target) {
    ItemRef chest = target.equipment(EquipmentSlot.CHEST);
    if (chest != null && !chest.isEmpty()) {
      return chest.type();
    }
    for (EquipmentSlot slot : EquipmentSlot.values()) {
      ItemRef item = slot.isArmor() ? target.equipment(slot) : null;
      if (item != null && !item.isEmpty()) {
        return item.type();
      }
    }
    return null;
  }

  /** Whether {@code armor} is a metal or gem piece, which clinks when it flakes. */
  public static boolean metal(@Nullable Id armor) {
    String path = armor == null ? "" : armor.path();
    return path.startsWith("iron_") || path.startsWith("chainmail_") || path.startsWith("golden_")
        || path.startsWith("diamond_") || path.startsWith("netherite_") || path.startsWith("copper_");
  }

  /** The block a plain-tier flake of {@code armor} shows. */
  public static Id flakeBlock(@Nullable Id armor) {
    String path = armor == null ? "" : armor.path();
    if (path.startsWith("iron_")) {
      return Id.minecraft("iron_block");
    }
    if (path.startsWith("chainmail_")) {
      return Id.minecraft("chain");
    }
    if (path.startsWith("golden_")) {
      return Id.minecraft("gold_block");
    }
    if (path.startsWith("diamond_")) {
      return Id.minecraft("diamond_block");
    }
    if (path.startsWith("netherite_")) {
      return Id.minecraft("netherite_block");
    }
    if (path.startsWith("copper_")) {
      return Id.minecraft("copper_block");
    }
    if (path.startsWith("leather_")) {
      return Id.minecraft("brown_wool");
    }
    if (path.startsWith("turtle_")) {
      return Id.minecraft("green_terracotta");
    }
    return Id.minecraft("tuff");
  }

  /** The colour of a pack-tier flake of {@code armor}, matching the modded flakes. */
  public static Rgb flakeColour(@Nullable Id armor) {
    String path = armor == null ? "" : armor.path();
    if (path.startsWith("iron_")) {
      return Rgb.of(0xC8CCD0);
    }
    if (path.startsWith("chainmail_")) {
      return Rgb.of(0x9A9EA4);
    }
    if (path.startsWith("golden_")) {
      return Rgb.of(0xE8C04A);
    }
    if (path.startsWith("diamond_")) {
      return Rgb.of(0x5FD6D0);
    }
    if (path.startsWith("netherite_")) {
      return Rgb.of(0x4A4448);
    }
    if (path.startsWith("copper_")) {
      return Rgb.of(0xC47A48);
    }
    if (path.startsWith("leather_")) {
      return Rgb.of(0x8A6A4A);
    }
    if (path.startsWith("turtle_")) {
      return Rgb.of(0x4A8A4A);
    }
    return Rgb.of(0x7A7A70);
  }
}
