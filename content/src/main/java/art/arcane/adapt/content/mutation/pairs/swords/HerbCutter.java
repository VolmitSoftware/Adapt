package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.sword.SwordsMachete;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Swords leading Brewing, third ability: Machete cuts turn up brewing ingredients, a spider eye from cobwebs, sugar
 * from sugar cane and glistering slices from melon stems.
 */
public final class HerbCutter extends PairAbility<HerbCutter.Config> {
  private static final Map<Id, Id> INGREDIENTS = Map.of(
      Id.minecraft("cobweb"), Id.minecraft("spider_eye"),
      Id.minecraft("sugar_cane"), Id.minecraft("sugar"),
      Id.minecraft("melon_stem"), Id.minecraft("glistering_melon_slice"),
      Id.minecraft("attached_melon_stem"), Id.minecraft("glistering_melon_slice"));

  public HerbCutter(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glistering_melon_slice"));
    requires(SwordsMachete.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOW, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) <= 0) {
      return;
    }
    SwordsKit.MacheteSwing swing = SwordsKit.macheteSwing(e);
    if (swing != null) {
      fire(swing.player(), null, swing.center(), false, swing);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    SwordsKit.MacheteSwing swing = context(SwordsKit.MacheteSwing.class);
    if (swing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<BlockRef> herbs = Cuttings.sphere(swing.center(), swing.radius(), getConfig().maxPlantsPerSwing,
        (BlockRef block) -> INGREDIENTS.containsKey(block.type()) && !Mutations.farmed(block)
            && Cuttings.mayCut(this, player, block));
    if (herbs.isEmpty()) {
      return Outcome.MISSED;
    }
    double chance = byLevel(getConfig().chanceByLevel, use.level());
    List<ItemRef> found = new ArrayList<>();
    for (BlockRef herb : herbs) {
      Id ingredient = INGREDIENTS.get(herb.type());
      herb.breakNaturally(swing.sword());
      if (ThreadLocalRandom.current().nextDouble() < chance) {
        found.add(Cuttings.item(ingredient, 1));
      }
    }
    Cuttings.give(player, found, swing.center());
    if (!found.isEmpty()) {
      cue(player.location().add(0, 1, 0), new FxCue(SwordsPairCues.HERB_CUTTER, FxArgs.builder().vector("from", swing.center().position()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
          .particle(Particles.WITCH, 4, 0, 0, 0, 0.2D, 0D));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Machete cuts can turn up a spider eye, sugar or glistering melon slice in your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance per cut plant to turn up an ingredient at levels 1, 2 and 3.", impact = "Higher values give more brewing ingredients.")
    double[] chanceByLevel = {0.05D, 0.10D, 0.15D};
    @ConfigDoc(value = "Most cobwebs, canes and stems one swing cuts.", impact = "Higher values cut more per swing.")
    int maxPlantsPerSwing = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{1_500L, 1_250L, 1_000L};
    }
  }
}
