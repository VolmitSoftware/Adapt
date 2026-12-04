package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Herbalism leading Brewing, second ability: Herbalist's Luck also rolls brewing ingredients. */
public final class WildPantry extends PairAbility<WildPantry.Config> {
  private static final Set<Id> GRASSES = Set.of(Id.minecraft("short_grass"), Id.minecraft("tall_grass"));
  private static final Id MELON = Id.minecraft("melon");
  private static final Id CARROTS = Id.minecraft("carrots");
  private static final Id SPIDER_EYE = Id.minecraft("spider_eye");
  private static final Id GLISTERING_MELON = Id.minecraft("glistering_melon_slice");
  private static final Id GOLDEN_CARROT = Id.minecraft("golden_carrot");

  public WildPantry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glistering_melon_slice"));
    requires(HerbalismLuck.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.NORMAL)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (player == null || getActiveLevel(player) <= 0 || ingredient(e.brokenState()) == null) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()) || Mutations.farmedHarvest(e.block()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockDropItemEvent e = context(BlockDropItemEvent.class);
    HerbalismLuck luck = PairAbility.owned(HerbalismLuck.ID, HerbalismLuck.class);
    PlayerRef player = use.player();
    Id drop = e == null ? null : ingredient(e.brokenState());
    int luckLevel = HerbalismParts.level(HerbalismLuck.ID, player);
    if (drop == null || luck == null || luckLevel <= 0) {
      return Outcome.MISSED;
    }
    double chance = luck.getEffectiveness(luckLevel) * byLevel(getConfig().shareByLevel, use.level());
    if (GOLDEN_CARROT.equals(drop)) {
      chance *= getConfig().goldenCarrotShare;
    }
    if (ThreadLocalRandom.current().nextDouble(100D) >= chance) {
      return Outcome.MISSED;
    }
    e.block().world().dropItem(e.block().center().position(), AdaptApi.platform().host().items().create(drop, 1));
    HerbalismLuck.luckySparkle(this, player, e.block().location(), Id.minecraft("bubble_pop"), new Rgb(150, 90, 200),
        Sounds.BLOCK_BREWING_STAND_BREW);
    return Outcome.INSTANT;
  }

  private static @Nullable Id ingredient(BlockStateRef broken) {
    Id type = broken.type();
    if (GRASSES.contains(type)) {
      return SPIDER_EYE;
    }
    if (MELON.equals(type)) {
      return GLISTERING_MELON;
    }
    if (CARROTS.equals(type) && broken.age() >= 0 && broken.age() == broken.maxAge()) {
      return GOLDEN_CARROT;
    }
    return null;
  }

  @ConfigDescription("Herbalist's Luck also rolls spider eyes from grass, glistering melon from melons and golden carrots from carrots.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Herbalist's Luck's chance used for ingredients at levels 1, 2 and 3.", impact = "Higher values drop ingredients more often.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Share of that chance a ripe carrot rolls a golden carrot with.", impact = "Higher values make golden carrots more common.")
    double goldenCarrotShare = 0.25D;
  }
}
