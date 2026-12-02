package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCombat;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.UUID;

/** Golemancy leading Taming, second ability: a mob that hurts one of your pets near a Guardian becomes its target. */
public final class PetWarden extends PairAbility<PetWarden.Config> {
  public PetWarden(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wolf_spawn_egg"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof LivingRef pet) || pet.tameOwner() == null) {
      return;
    }
    LivingRef attacker = Golems.attacker(e.damager());
    UUID ownerId = pet.tameOwner();
    PlayerRef owner = AdaptApi.platform().host().player(ownerId);
    if (owner == null || attacker == null || attacker instanceof PlayerRef || ownerId.equals(attacker.tameOwner())
        || Golems.of(attacker).isPresent() || getActiveLevel(owner) <= 0) {
      return;
    }
    fire(owner, attacker, pet.location(), false, pet);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef pet = context(LivingRef.class);
    LivingRef attacker = use.target();
    if (pet == null || attacker == null || !canPVE(use.player(), attacker)) {
      return Outcome.MISSED;
    }
    GolemHandle warden = Golems.nearest(Golems.near(use.player().uuid(), pet.location(), byLevel(getConfig().radiusByLevel, use.level()),
        (GolemHandle h) -> Golems.runs(h, GolemCoreType.GUARDIAN) && GolemCombat.enabled(h)), pet.location());
    if (warden == null) {
      return Outcome.MISSED;
    }
    MobRef golem = warden.entity();
    long until = System.currentTimeMillis() + getConfig().commandMillis;
    AdaptApi.scheduler().runEntity(golem, () -> GolemancyRuntime.brain(golem).ifPresent((GolemBrain brain) -> brain.command(attacker, until)));
    if (!MarkViews.entity(getId().toString(), "target", use.player(), attacker, Golems.TARGET, (int) (getConfig().commandMillis / 50L))) {
      fx(attacker.location().add(0, attacker.height(), 0), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, use.player()).burst(Particles.ANGRY_VILLAGER, 2, 0.3D);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A mob that hurts one of your pets near a Guardian golem becomes that golem's target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from the hurt pet within which a Guardian takes up its defence at levels 1, 2 and 3.", impact = "Higher values guard pets from farther away.")
    double[] radiusByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "How long the Guardian stays on the attacker before it returns, in milliseconds.", impact = "Higher values keep the Guardian on it longer.")
    long commandMillis = 15_000L;
  }
}
