package art.arcane.adapt.content.mutation.pairs.taming;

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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;

/**
 * Taming leading Herbalism, first ability: a share of every hit your pets take near you is paid from your food and
 * saturation with Iron Stomach's own absorb, down to a food floor that keeps you sprinting.
 */
public final class FullBellies extends PairAbility<FullBellies.Config> {
  private final Map<UUID, Long> cuedAt = playerState();

  public FullBellies(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_porkchop"));
    requires(IronStomach.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().radius, 0), 2);
    statLore(v, getConfig().foodFloor, 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.entity() instanceof LivingRef pet)) {
      return;
    }
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || getActiveLevel(owner) <= 0 || !requirementsMet(owner) || !within(owner, pet)) {
      return;
    }
    fire(owner, null, pet.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    IronStomach stomach = owned(IronStomach.ID, IronStomach.class);
    if (e == null || stomach == null || !(e.entity() instanceof LivingRef pet)) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    double absorbed = stomach.absorbFor(owner, e, byLevel(getConfig().shareByLevel, use.level()), getConfig().foodFloor);
    if (absorbed <= 0D) {
      return Outcome.MISSED;
    }
    cue(owner, pet);
    return Outcome.QUIET;
  }

  private boolean within(PlayerRef owner, LivingRef pet) {
    return pet.location().sameWorld(owner.location())
        && pet.location().distanceSquared(owner.location()) <= getConfig().radius * getConfig().radius;
  }

  private void cue(PlayerRef owner, LivingRef pet) {
    long now = System.currentTimeMillis();
    Long last = cuedAt.get(owner.uuid());
    if (last != null && now - last < getConfig().cueGapMillis) {
      return;
    }
    cuedAt.put(owner.uuid(), now);
    Loc at = pet.location().add(0D, pet.height() * 0.5D, 0D);
    cue(at, new FxCue(TamingDeclarations.CUE_FULL_BELLIES,
            FxArgs.builder().vector("from", owner.location().add(0D, getConfig().bellyHeight, 0D).position()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> {
          fallback.burst(Particles.HAPPY_VILLAGER, 3, 0.3D);
          fallback.sound(Sounds.ENTITY_GENERIC_EAT, 0.25F, 1.3F);
        });
  }

  @ConfigDescription("Part of the damage your pets take comes out of your food bar, down to a food floor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of a pet's hit paid from your food and saturation at levels 1, 2 and 3.", impact = "Higher values shield pets more and drain your food faster.")
    double[] shareByLevel = {0.35D, 0.5D, 0.65D};
    @ConfigDoc(value = "Farthest a pet can be from you for its hits to be paid from your food, in blocks.", impact = "Higher values cover pets farther away.")
    double radius = 24D;
    @ConfigDoc(value = "Food and saturation your bar never drops below to pay for a pet.", impact = "Higher values keep more food for yourself; Iron Stomach's own floor still applies.")
    int foodFloor = 7;
    @ConfigDoc(value = "Least time between two absorb cues for one owner, in milliseconds.", impact = "Higher values show the effect less often in a fast fight.")
    long cueGapMillis = 400L;
    @ConfigDoc(value = "Height above your feet the absorb ribbon starts from, in blocks.", impact = "Changes only where the ribbon leaves you.")
    double bellyHeight = 0.9D;
  }
}
