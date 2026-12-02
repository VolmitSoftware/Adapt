package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.List;
import java.util.Optional;

/**
 * Brewing leading Enchanting, second ability: glass bottles brewed with lapis bottle the brewer's own experience as
 * bottles o' enchanting, losing some on the way. A bottle the brewer cannot pay for goes back to glass.
 */
public final class DistilledLevels extends PairAbility<DistilledLevels.Config> {
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Id EXPERIENCE_BOTTLE = Id.minecraft("experience_bottle");
  private final BrewingRecipe recipe;

  public DistilledLevels(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    recipe = new BrewingRecipe(Id.adapt("brewing-distilled-levels"), Id.minecraft("lapis_lazuli"),
        AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1),
        AdaptApi.platform().host().items().create(EXPERIENCE_BOTTLE, 1), 400, 20);
    registerBrewingRecipe(recipe);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().lossByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  /** The brew fills the bottles before anyone pays, so a brew nobody paid for turns back into glass bottles. */
  @Handle(priority = EventPriority.HIGH)
  public void on(AdaptBrewCompleteEvent e) {
    if (StandBrews.recipe(this, e) == null) {
      return;
    }
    PlayerRef brewer = StandBrews.brewer(e);
    boolean paid = brewer != null && getActiveLevel(brewer) > 0 && fire(brewer, null, e.block().center(), false, e);
    if (!paid) {
      StandBrews.stand(e).ifPresent((BrewingStandRef stand) -> {
        for (int slot : StandBrews.filled(stand, recipe)) {
          stand.setBottle(slot, AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1));
        }
      });
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    AdaptBrewCompleteEvent e = context(AdaptBrewCompleteEvent.class);
    Optional<BrewingStandRef> stand = e == null ? Optional.empty() : StandBrews.stand(e);
    if (stand.isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int cost = (int) Math.ceil(getConfig().experiencePerBottle / (1D - byLevel(getConfig().lossByLevel, use.level())));
    List<Integer> slots = StandBrews.filled(stand.get(), recipe);
    int paid = 0;
    for (int slot : slots) {
      if (player.totalExperience() >= cost) {
        player.giveExp(-cost);
        Brews.fly(AdaptApi.platform().host().items().create(Id.minecraft("experience_bottle"), 1),
            player.location().add(0D, 1D, 0D), use.center());
        paid++;
      } else {
        ItemRef glass = AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1);
        stand.get().setBottle(slot, glass);
      }
    }
    if (paid <= 0) {
      return Outcome.MISSED;
    }
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.XP_DISTILL), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.ENCHANT, 12, 0.3D, 0.3D, 0.3D, 0.2D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Lapis brews glass bottles into bottles o' enchanting from your own experience.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the experience lost on the way at levels 1, 2 and 3.", impact = "Lower values bottle more of what you pay.")
    double[] lossByLevel = {0.3D, 0.2D, 0.1D};
    @ConfigDoc(value = "Experience a bottle o' enchanting gives back on average.", impact = "Higher values charge more per bottle.")
    double experiencePerBottle = 7D;
  }
}
