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
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Seaborne leading Discovery, second ability: sunken containers you open can hold a pottery sherd or a trim template. */
public final class SunkenRelics extends PairAbility<SunkenRelics.Config> {
  private static final DataKey<Byte> ROLLED = DataKey.adapt("seaborne_sunken_relics", DataCodecs.BYTE);
  private static final List<Id> RELICS = List.of(Id.minecraft("angler_pottery_sherd"), Id.minecraft("shelter_pottery_sherd"),
      Id.minecraft("snort_pottery_sherd"), Id.minecraft("explorer_pottery_sherd"), Id.minecraft("prize_pottery_sherd"),
      Id.minecraft("heart_pottery_sherd"), Id.minecraft("coast_armor_trim_smithing_template"),
      Id.minecraft("tide_armor_trim_smithing_template"), Id.minecraft("wayfinder_armor_trim_smithing_template"));

  public SunkenRelics(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("angler_pottery_sherd"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.holderBlock();
    if (block == null || block.container() == null || getActiveLevel(player) <= 0 || !SeaborneSalvage.submerged(block)) {
      return;
    }
    DataHolder data = block.blockEntityData();
    if (data == null || data.has(ROLLED)) {
      return;
    }
    data.set(ROLLED, (byte) 1);
    fire(player, null, block.center(), Mutations.farmed(block), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    InventoryOpenEvent e = context(InventoryOpenEvent.class);
    if (e == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    InventoryRef inventory = e.inventory();
    Id relic = RELICS.get(ThreadLocalRandom.current().nextInt(RELICS.size()));
    if (!inventory.addItem(SeaborneKit.item(relic, 1)).isEmpty()) {
      return Outcome.MISSED;
    }
    cue(use.at(),
        new FxCue(SeaborneDeclarations.Cues.RELIC_GLOW, FxArgs.builder().entity("target", use.player().uuid()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.GLOW, 8, 0D, 0.3D, 0D, 0.4D, 0D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.6F, 1.1F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A sunken chest or barrel you open for the first time can hold a pottery sherd or an armor trim template.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a sunken container holds a relic at levels 1, 2 and 3.", impact = "Higher values find relics more often.")
    double[] chanceByLevel = {1D / 12D, 1D / 8D, 1D / 5D};
  }
}
