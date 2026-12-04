package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.UUID;

/** Rift leading Taming, third ability: a Void Skin save lands you beside your nearest pet. */
public final class PetAnchor extends PairAbility<PetAnchor.Config> {
  private static final Id CUE = Id.adapt("rift/pet_anchor");

  private static final int MAX_CANDIDATES = 32;

  public PetAnchor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("respawn_anchor"));
    requires(RiftVoidSkin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOW)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !RiftMoves.isVoidSave(e)) {
      return;
    }
    LivingRef pet = nearestPet(player, RiftMoves.from(e), byLevel(getConfig().radiusByLevel, getActiveLevel(player)));
    if (pet != null) {
      fire(player, pet, pet.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    LivingRef pet = use.target();
    if (e == null || pet == null) {
      return Outcome.MISSED;
    }
    Loc spot = RiftSaveReactions.nearestStandable(pet.location(), 2, 2);
    if (spot == null || !RiftBlinkShifts.redirect(this, e, spot)) {
      return Outcome.MISSED;
    }
    Loc hit = RiftMoves.from(e).add(0D, 1D, 0D);
    RiftFidelity.tether(use.player(), "pet-anchor", hit, pet.location().add(0D, 0.5D, 0D), 20);
    cue(pet.location(), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter cueFx) -> {
      cueFx.particle(Particles.HEART, 2, 0, 0.8D, 0, 0.3D, 0D);
      RiftCues.riseRig(this, pet.location(), use.player(), 1.6D);
    });
    return Outcome.INSTANT;
  }

  private static LivingRef nearestPet(PlayerRef player, Loc from, double radius) {
    if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(from, radius, radius)) {
      return null;
    }
    UUID owner = player.uuid();
    List<EntityRef> candidates = from.world().entitiesIn(Box.around(from.position(), radius, radius, radius),
        (EntityRef entity) -> entity instanceof LivingRef && entity.has(EntityTrait.TAMEABLE));
    LivingRef best = null;
    double bestSquared = radius * radius;
    int seen = 0;
    for (EntityRef entity : candidates) {
      if (++seen > MAX_CANDIDATES) {
        break;
      }
      LivingRef pet = (LivingRef) entity;
      if (!pet.isValid() || pet.isDead() || !owner.equals(pet.tameOwner())
          || !AdaptApi.platform().host().animals().isTamed(pet)) {
        continue;
      }
      double squared = pet.location().distanceSquared(from);
      if (squared <= bestSquared) {
        best = pet;
        bestSquared = squared;
      }
    }
    return best;
  }

  @ConfigDescription("A Void Skin save lands you beside your nearest pet instead of a random safe spot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a pet can be from where you were hit, in blocks, at levels 1, 2 and 3.", impact = "Higher values let a save reach pets farther away.")
    double[] radiusByLevel = {16D, 24D, 32D};
  }
}
