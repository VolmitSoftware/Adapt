package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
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
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/** Seaborne leading Crafting, third ability: damaged gear in a sunken chest you open comes out partly repaired. */
public final class SalvagersKit extends PairAbility<SalvagersKit.Config> {
  private static final DataKey<Byte> MENDED = DataKey.adapt("seaborne_salvagers_kit", DataCodecs.BYTE);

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

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.holderBlock();
    if (block == null || block.container() == null || getActiveLevel(player) <= 0 || !SeaborneSalvage.submerged(block)) {
      return;
    }
    DataHolder data = block.blockEntityData();
    if (data == null || data.has(MENDED)) {
      return;
    }
    data.set(MENDED, (byte) 1);
    fire(player, null, block.center(), Mutations.farmed(block), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryOpenEvent e = context(InventoryOpenEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    InventoryRef inventory = e.inventory();
    double share = byLevel(getConfig().repairByLevel, use.level());
    int mended = 0;
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (item == null || item.isEmpty() || item.maxDamage() <= 0 || item.damage() <= 0 || item.isUnbreakable()) {
        continue;
      }
      ItemRef repaired = item.copy();
      repaired.setDamage((int) Math.round(item.damage() * (1D - share)));
      inventory.setItem(slot, repaired);
      mended++;
    }
    if (mended == 0) {
      return Outcome.MISSED;
    }
    cue(use.at(), new FxCue(SeaborneDeclarations.Cues.RELIC_GLOW, FxArgs.EMPTY), FxPriority.GAMEPLAY, FxKind.AESTHETIC,
        use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.WAX_ON, 8, 0D, 0.3D, 0D, 0.4D, 0D)
        .sound(Sounds.BLOCK_ANVIL_USE, 0.4F, 1.4F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Damaged tools and armor in a sunken chest you open for the first time come out partly repaired, as Tinkerer would fix them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the lost durability restored at levels 1, 2 and 3.", impact = "Higher values give back better gear.")
    double[] repairByLevel = {0.25D, 0.5D, 0.75D};
  }
}
