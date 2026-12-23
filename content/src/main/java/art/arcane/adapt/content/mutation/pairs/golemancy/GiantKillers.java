package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Golemancy leading Hunter, third ability: your golems deal part of your Big Game Hunter bonus to big game. */
public final class GiantKillers extends PairAbility<GiantKillers.Config> {
  public GiantKillers(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_sword"));
    requires(HunterBigGameHunter.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Golems.Hit hit = Golems.hit(e, false);
    if (hit == null || getActiveLevel(hit.owner()) <= 0 || !HunterBigGameHunter.isLargeQuarry(hit.other())) {
      return;
    }
    fire(hit.owner(), hit.other(), hit.other().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    HunterBigGameHunter hunter = PairAbility.owned(HunterBigGameHunter.ID, HunterBigGameHunter.class);
    int hunterLevel = Golems.level(hunter, use.player());
    LivingRef target = use.target();
    if (e == null || target == null || hunterLevel <= 0 || e.damage() <= 0D) {
      return Outcome.MISSED;
    }
    double bonus = hunter.getBonusDamage(hunterLevel) * byLevel(getConfig().shareByLevel, use.level());
    if (bonus <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + bonus));
    cue(target.location().add(0, target.height() * 0.5D, 0), new FxCue(GolemancyDeclarations.CUE_HEAVY_CRIT,
            FxArgs.builder().number("width", target.width()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 4, 0.25D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your golems deal part of your Big Game Hunter bonus against ravagers, wardens, iron golems and other big game.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your Big Game Hunter damage bonus your golems deal, at levels 1, 2 and 3. 1 is all of it.", impact = "Higher values make golems hit big game harder.")
    double[] shareByLevel = {0.75D, 1D, 1.25D};
  }
}
