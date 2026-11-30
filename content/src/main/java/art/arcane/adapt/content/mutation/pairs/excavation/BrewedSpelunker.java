package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Excavation leading Brewing, second ability: drinking a Night Vision potion burns it as Super-Seeing Spelunker's fuel,
 * outlining the ores around you while its effect lasts, up to a cap. Any Night Vision potion counts; brewed ones carry
 * no owner stamp to tell them apart.
 */
public final class BrewedSpelunker extends PairAbility<BrewedSpelunker.Config> {
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");

  public BrewedSpelunker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glow_berries"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().outlineSecondsByLevel, level) * 1000L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    if (getActiveLevel(e.player()) > 0 && nightVision(e.item())) {
      fire(e.player(), null, e.player().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockRef center = player.world().blockAt(player.location());
    List<BlockRef> ores = Ores.near(center, getConfig().radius, getConfig().maxMarks);
    if (ores.isEmpty()) {
      return Outcome.MISSED;
    }
    Ores.show(this, player, ores, byLevel(getConfig().outlineSecondsByLevel, use.level()), 20);
    return Outcome.INSTANT;
  }

  private static boolean nightVision(ItemRef item) {
    if (item == null || !Digging.is(item.type(), "potion")) {
      return false;
    }
    PotionContents contents = item.potionContents().orElse(PotionContents.EMPTY);
    Id potion = contents.potion();
    if (potion != null && potion.path().endsWith("night_vision")) {
      return true;
    }
    for (EffectInstance effect : contents.customEffects()) {
      if (NIGHT_VISION.equals(effect.type())) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Drinking Night Vision outlines the ores around you while it lasts.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds of ore outline at levels 1, 2 and 3.", impact = "Higher values keep the outline up longer.")
    int[] outlineSecondsByLevel = {10, 20, 30};
    @ConfigDoc(value = "Blocks around you swept for ores; the sweep caps its reads.", impact = "Higher values find farther ores.")
    int radius = 8;
    @ConfigDoc(value = "Most ores outlined at once.", impact = "Higher values show more ores.")
    int maxMarks = 16;
  }
}
