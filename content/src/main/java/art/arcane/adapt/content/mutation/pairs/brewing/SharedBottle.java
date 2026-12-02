package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** Brewing leading Taming, second ability: drinking a helpful brew of yours shares its effects with nearby pets. */
public final class SharedBottle extends PairAbility<SharedBottle.Config> {
  public SharedBottle(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !Brews.brewedBy(e.item(), player)
        || !Brews.allHelpful(Brews.effects(e.item()))) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerItemConsumeEvent e = context(PlayerItemConsumeEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = Brews.effects(e.item());
    double share = byLevel(getConfig().shareByLevel, use.level());
    List<LivingRef> pets = TamePets.near(use.player(), byLevel(getConfig().radiusByLevel, use.level()));
    int shared = 0;
    for (LivingRef pet : pets) {
      if (shared >= getConfig().maxPets) {
        break;
      }
      for (EffectInstance effect : effects) {
        if (!effect.isInfinite() && !Brews.instant(effect.type())) {
          Brews.give(pet, Brews.stretched(effect, share));
        }
      }
      Brews.thread(use.player(), getId().toString(), pet.uuid().toString(), use.player().location().add(0D, 1D, 0D),
          pet.location().add(0D, 0.6D, 0D), Rgb.of(0x9FE37A), 20);
      cue(pet.location().add(0D, 0.8D, 0D), FxCue.of(BrewingDeclarations.Cues.SHARED_POOL), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
          (FxEmitter fallback) -> fallback
          .particle(Particles.HAPPY_VILLAGER, 6, 0.3D, 0.3D, 0.3D, 0D, 0D));
      shared++;
    }
    return shared > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Drinking a helpful potion you brewed gives its effects to your pets close by for part of the time.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How close a pet must be, in blocks, at levels 1, 2 and 3.", impact = "Higher values reach pets farther away.")
    double[] radiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Share of the potion's length the pets get, at levels 1, 2 and 3.", impact = "Higher values keep pets buffed longer.")
    double[] shareByLevel = {0.25D, 0.4D, 0.5D};
    @ConfigDoc(value = "Most pets one drink reaches.", impact = "Higher values share with bigger packs.")
    int maxPets = 8;
  }
}
