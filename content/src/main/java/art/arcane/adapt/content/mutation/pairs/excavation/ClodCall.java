package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationClodHurler;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

/**
 * Excavation leading Taming, first ability: a clod marks the mob it hits for your pets, as Alpha's Command does, with
 * no bone spent. The mob glows while marked and your nearest pets go for it.
 */
public final class ClodCall extends PairAbility<ClodCall.Config> {
  private static final Id GLOWING = Id.minecraft("glowing");
  private static final Rgb PET_MARK = new Rgb(240, 180, 60);
  public ClodCall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bell"));
    requires(ExcavationClodHurler.ID);
    Clods.route(this, this::clod);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().markTicksByLevel, level) * 50D, 1), 1);
    statLore(v, byLevel(getConfig().petsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    clod(Clods.of(e));
  }

  private void clod(@Nullable Clods.Hit hit) {
    if (hit != null && getActiveLevel(hit.owner()) > 0) {
      fire(hit.owner(), hit.target(), hit.impact(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int sent = Pets.send(player, target, byLevel(getConfig().petsByLevel, use.level()), getConfig().petRadius);
    if (sent <= 0) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().markTicksByLevel, use.level());
    if (!ExcavationFidelity.outline(getId().toString(), player, target, PET_MARK, ticks)) {
      target.addEffect(EffectInstance.of(GLOWING, ticks, 0).withParticles(false));
    }
    fx(player.location(), FxPriority.COMBAT, FxKind.FUNCTIONAL, player).sound(Sounds.ENTITY_WOLF_GROWL, 0.6F, 1.2F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Clod hits mark the mob for your pets, who go for it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the hit mob stays marked at levels 1, 2 and 3.", impact = "Higher values keep the mark up longer.")
    int[] markTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Pets that answer the mark at levels 1, 2 and 3.", impact = "Higher values send more of your pack.")
    int[] petsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks around you to look for pets.", impact = "Higher values call pets from farther away.")
    double petRadius = 24D;
  }
}
