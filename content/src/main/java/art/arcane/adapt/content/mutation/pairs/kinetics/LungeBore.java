package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityLungeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Kinetics leading Pickaxe, first ability: a spear lunge into stone cuts a 1 by 2 tunnel with your hotbar pickaxe. */
public final class LungeBore extends PairAbility<LungeBore.Config> {
  private static final Id CUE_BORE = Id.adapt("kinetics/lunge_bore");
  private static final Set<String> STONE = Set.of("stone", "cobblestone", "deepslate", "cobbled_deepslate", "tuff",
      "andesite", "diorite", "granite", "calcite", "netherrack", "blackstone", "basalt", "smooth_basalt");
  private static final int HOTBAR = 9;

  public LungeBore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate_bricks"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lengthByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityLungeEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || getActiveLevel(p) <= 0 || hotbarPickaxe(p) < 0) {
      return;
    }
    fire(p, null, p.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Vec3 look = p.location().direction().withY(0D);
    if (look.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    Vec3 step = look.normalize();
    Loc feet = p.location();
    if (BreakWavePort.current().available()) {
      List<BlockRef> tunnel = new ArrayList<>();
      ItemRef pickaxe = p.inventory().item(hotbarPickaxe(p));
      for (int i = 1; i <= byLevel(getConfig().lengthByLevel, use.level()); i++) {
        BlockPos column = feet.add(step.multiply(i + 0.3D)).blockPos();
        for (int dy = 0; dy <= 1; dy++) {
          BlockRef block = p.world().blockAt(column.x(), column.y() + dy, column.z());
          if (boreable(p, block, pickaxe)) {
            tunnel.add(block);
          }
        }
      }
      if (!tunnel.isEmpty() && BreakWavePort.current().start(p, tunnel, new BreakWaveSpec(2, 1, (BlockRef block) -> {
        int slot = hotbarPickaxe(p);
        if (slot >= 0) {
          bore(p, block, slot);
        }
      }, null))) {
        cue(feet.add(step.multiply(1.5D)).add(0D, 1D, 0D), KineticsKit.cue(CUE_BORE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p,
            (FxEmitter fx) -> { });
        return Outcome.INSTANT;
      }
    }
    int cut = 0;
    for (int i = 1; i <= byLevel(getConfig().lengthByLevel, use.level()); i++) {
      BlockPos column = feet.add(step.multiply(i + 0.3D)).blockPos();
      for (int dy = 0; dy <= 1; dy++) {
        int slot = hotbarPickaxe(p);
        if (slot < 0) {
          return cut > 0 ? Outcome.INSTANT : Outcome.MISSED;
        }
        BlockRef block = p.world().blockAt(column.x(), column.y() + dy, column.z());
        if (bore(p, block, slot)) {
          cut++;
        }
      }
    }
    if (cut <= 0) {
      return Outcome.MISSED;
    }
    cue(feet.add(step.multiply(1.5D)).add(0D, 1D, 0D), KineticsKit.cue(CUE_BORE, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
        .particle(Particles.CLOUD, 6, 0, 0.2D, 0, 0.3D, 0.03D)
        .sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 0.8F));
    return Outcome.INSTANT;
  }

  private boolean boreable(PlayerRef p, BlockRef block, ItemRef pickaxe) {
    return ((STONE.contains(block.type().path()) && block.type().isMinecraft()) || ItemKinds.isOre(block.state()))
        && block.isPreferredTool(pickaxe) && !Mutations.farmed(block) && canBlockBreak(p, block.location());
  }

  private boolean bore(PlayerRef p, BlockRef block, int slot) {
    if (!(STONE.contains(block.type().path()) && block.type().isMinecraft()) && !ItemKinds.isOre(block.state())) {
      return false;
    }
    ItemRef pickaxe = p.inventory().item(slot);
    if (!block.isPreferredTool(pickaxe) || Mutations.farmed(block) || !canBlockBreak(p, block.location())
        || !block.breakNaturally(pickaxe)) {
      return false;
    }
    wear(p.inventory(), slot, getConfig().wearPerBlock);
    return true;
  }

  /** The hotbar slot of the first pickaxe there, else -1. */
  static int hotbarPickaxe(PlayerRef p) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = p.inventory().item(slot);
      if (item != null && !item.isEmpty() && ItemKinds.isPickaxe(item)) {
        return slot;
      }
    }
    return -1;
  }

  /** Takes {@code amount} durability from the item in {@code slot}, breaking it when used up. */
  static void wear(PlayerInventoryRef inventory, int slot, int amount) {
    ItemRef item = inventory.item(slot);
    if (item == null || item.isEmpty() || item.isUnbreakable() || item.maxDamage() <= 0) {
      return;
    }
    int damage = item.damage() + amount;
    if (damage >= item.maxDamage()) {
      inventory.clear(slot);
      return;
    }
    item.setDamage(damage);
    inventory.setItem(slot, item);
  }

  @ConfigDescription("A spear lunge into stone, deepslate or ore cuts a 1 by 2 tunnel with your hotbar pickaxe.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tunnel length at levels 1, 2 and 3, in blocks.", impact = "Higher values cut deeper per lunge.")
    int[] lengthByLevel = {2, 3, 4};
    @ConfigDoc(value = "Pickaxe durability spent per block cut.", impact = "Higher values wear the pickaxe faster.")
    int wearPerBlock = 1;
  }
}
