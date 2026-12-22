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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Seaborne leading Crafting, third ability: damaged gear in a sunken chest you open comes out partly repaired. */
public final class SalvagersKit extends PairAbility<SalvagersKit.Config> {
  private static final DataKey<Byte> MENDED = DataKey.adapt("seaborne_salvagers_kit", DataCodecs.BYTE);
  private static final Id MEND = Id.minecraft("block.smithing_table.use");
  private static final Id SEAM = Id.minecraft("block.bubble_column.bubble_pop");
  private static final Set<InventoryKind> CHESTS = EnumSet.of(InventoryKind.CHEST, InventoryKind.BARREL,
      InventoryKind.SHULKER_BOX, InventoryKind.OTHER);
  private final Map<UUID, BlockRef> pending = new ConcurrentHashMap<>();

  public SalvagersKit(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().repairByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(InventoryOpenEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.holderBlock();
    if (block == null || block.container() == null || getActiveLevel(player) <= 0
        || !SeaborneSalvage.submerged(block) || Mutations.farmed(block) || !canInteract(player, block.location())) {
      return;
    }
    DataHolder data = block.blockEntityData();
    if (data == null || data.has(MENDED)) {
      return;
    }
    data.set(MENDED, (byte) 1);
    fire(player, null, block.center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryOpenEvent e = context(InventoryOpenEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    InventoryRef inventory = e.inventory();
    double share = Math.clamp(byLevel(getConfig().repairByLevel, use.level()), 0D, 1D);
    int mended = 0;
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (item == null || item.isEmpty() || item.maxDamage() <= 0 || item.damage() <= 0 || item.isUnbreakable()) {
        continue;
      }
      ItemRef repaired = item.copy();
      repaired.setDamage((int) Math.floor(item.damage() * (1D - share)));
      inventory.setItem(slot, repaired);
      mended++;
    }
    if (mended == 0) {
      return Outcome.MISSED;
    }
    BlockRef block = e.holderBlock();
    Fx.sound(this, use.player(), use.center(), MEND, 0.6F, 1.1F, FxKind.AESTHETIC);
    if (block != null) {
      pending.put(use.player().uuid(), block);
    }
    return Outcome.INSTANT;
  }

  /** The first close after a mend: the chest's lid pushes air out of its seam, where anyone near can see it. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    BlockRef block = pending.remove(e.player().uuid());
    if (block == null || !CHESTS.contains(e.viewKind()) || block.container() == null) {
      return;
    }
    double yaw = faceYaw(block.state().property("facing"));
    Loc face = block.center().add(-Math.sin(Math.toRadians(yaw)) * 0.5D, 0D, Math.cos(Math.toRadians(yaw)) * 0.5D);
    Fx.cue(this, face, new FxCue(SeaborneDeclarations.Cues.SALVAGE_MEND, FxArgs.builder().number("yaw", yaw).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, e.player(), (FxEmitter fallback) -> fallback
            .particle(Particles.BUBBLE, 3, 0D, 0.1D, 0D, 0.3D, 0.05D)
            .particle(Particles.CRIT, 3, 0D, 0.1D, 0D, 0.3D, 0.05D)
            .particle(Particles.WAX_ON, 2, 0D, 0.1D, 0D, 0.3D, 0D)
            .sound(SEAM, 0.3F, 1.2F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pending.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockBreakEvent e) {
    BlockPos broken = e.block().pos();
    pending.values().removeIf((BlockRef block) -> block.pos().equals(broken) && block.world().equals(e.block().world()));
  }

  /** Minecraft yaw of a block's {@code facing} property, south when it has none. */
  static double faceYaw(@Nullable String facing) {
    if (facing == null) {
      return 0D;
    }
    return switch (facing) {
      case "west" -> 90D;
      case "north" -> 180D;
      case "east" -> -90D;
      default -> 0D;
    };
  }

  @ConfigDescription("Restore every worn tool and piece of armor in a sunken chest the first time you open it. Rank III brings the entire haul back to full durability.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the lost durability restored at levels 1, 2 and 3.", impact = "Higher values give back better gear.")
    double[] repairByLevel = {0.5D, 0.75D, 1D};
  }
}
