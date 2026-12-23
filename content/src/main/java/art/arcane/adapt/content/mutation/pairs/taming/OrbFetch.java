package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ExperienceOrbRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.UUID;

/** Taming leading Enchanting, second ability: experience orbs out of your reach are carried back to you by idle wolves. */
public final class OrbFetch extends WolfErrandAbility<OrbFetch.Config> {

  public OrbFetch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
    requires(TamingFetch.ID);
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (PetEvents.level(TamingFetch.ID, player) <= 0) {
      return Outcome.MISSED;
    }
    double reach = byLevel(getConfig().reachByLevel, use.level());
    double floor = getConfig().pickupReach * getConfig().pickupReach;
    int sent = 0;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (errands.running(player.uuid()) >= getConfig().maxTrips) {
        break;
      }
      if (!(entity instanceof ExperienceOrbRef orb) || !orb.isValid() || errands.claimed(orb.uuid())
          || orb.location().distanceSquared(player.location()) <= floor) {
        continue;
      }
      MobRef wolf = availableWolf(player, reach, orb.location(), (MobRef candidate) -> true);
      if (wolf != null && errands.send(player, wolf, orb.location(), orb.uuid(), getConfig().walkSpeed, getConfig().tripMillis,
          (MobRef carrier) -> take(orb))) {
        sent++;
      }
    }
    return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private WolfErrands.Load take(ExperienceOrbRef orb) {
    if (!orb.isValid() || orb.isDead() || orb.experience() <= 0) {
      return null;
    }
    int points = orb.experience() * Math.max(1, orb.count());
    orb.remove();
    return new WolfErrands.Load() {
      private FxAttach carried = FxAttach.NONE;

      @Override
      public void deliver(PlayerRef owner, MobRef wolf) {
        carried.end();
        owner.giveExp(points);
        cue(DosedBite.mouth(wolf), new FxCue(TamingDeclarations.CUE_ORB_DELIVER, FxArgs.builder().entity("to", owner.uuid())
                .vector("direction", wolf.location().direction()).build()), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
            (FxEmitter fallback) -> fallback.only(owner).sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.5F, 1F));
      }

      @Override
      public void drop(Loc at, UUID ownerId) {
        carried.end();
        at.world().spawnExperience(at.position(), points);
      }

      @Override
      public void show(ContentComponent component, MobRef wolf) {
        carried = Fx.attach(OrbFetch.this, wolf, new FxCue(TamingDeclarations.CUE_ORB_CARRY,
            FxArgs.builder().integer("points", points).build()), FxKind.AESTHETIC, null);
      }
    };
  }

  @ConfigDescription("Idle wolves carry distant experience orbs to you. Stand a wolf up empty-handed to send it for an orb immediately.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the fetch at levels 1, 2 and 3, in blocks.", impact = "Higher values fetch orbs from farther.")
    double[] reachByLevel = {8D, 12D, 16D};
    @ConfigDoc(value = "Distance in blocks within which orbs are left for you to pick up.", impact = "Higher values leave more orbs alone.")
    double pickupReach = 3D;
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 15_000L;
    @ConfigDoc(value = "Most trips running for one player at a time.", impact = "Higher values send more wolves at once.")
    int maxTrips = 3;
  }
}
