package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.adaptation.taming.upgraded.BeastmastersWhistle;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Taming leading Kinetics, second ability: the pet Beast Recall brings back lands beside you with a small Windburst
 * that throws mobs away from you, and the recall reaches farther.
 */
public final class CatapultRecall extends PairAbility<CatapultRecall.Config> {
  private final Map<UUID, Recall> pending = playerState();

  public CatapultRecall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("firework_rocket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !e.action().isRightClick() || !player.isSneaking() || !recalls(player)) {
      return;
    }
    double reach = byLevel(getConfig().reachByLevel, getActiveLevel(player));
    Loc at = player.location();
    LivingRef pet = TamePets.nearest(player, reach, (LivingRef candidate) -> candidate.location().distanceSquared(at) > 9D);
    if (pet != null) {
      pending.put(player.uuid(), new Recall(pet, pet.location()));
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    Recall recall = pending.remove(player.uuid());
    if (recall == null) {
      return;
    }
    LivingRef pet = recall.pet;
    if (!pet.isValid() || !pet.location().sameWorld(player.location())) {
      return;
    }
    if (pet.location().distanceSquared(player.location()) > getConfig().landedWithin * getConfig().landedWithin) {
      pet.teleport(player.location(), TeleportCause.PLUGIN);
    }
    fire(player, null, player.location(), false, recall);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    pending.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Recall recall = context(Recall.class);
    if (recall == null) {
      return Outcome.MISSED;
    }
    double radius = getConfig().burstRadius;
    Loc center = player.location();
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof LivingRef mob && entity.has(EntityTrait.ENEMY) && !(entity instanceof PlayerRef)
          && canPVE(player, mob)) {
        Vec3 away = mob.location().position().subtract(center.position()).withY(0);
        Vec3 push = away.lengthSquared() < 1.0E-4D ? new Vec3(0D, 0D, 0D) : away.normalize().multiply(getConfig().burstStrength);
        mob.setVelocity(push.withY(getConfig().burstLift));
      }
    }
    recall.pet.setVelocity(recall.pet.velocity().withY(getConfig().petHop));
    GuardFx.shock(center, radius, 0.8D, player);
    cue(center.add(0, 0.5D, 0), new FxCue(TamingDeclarations.CUE_CATAPULT_BURST, FxArgs.EMPTY),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.GUST, 3, 0.6D));
    return Outcome.INSTANT;
  }

  private boolean recalls(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || PetEvents.level(KineticsWindburst.ID, player) <= 0
        || !AdaptApi.content().item(BeastmastersWhistle.ID).map(whistle -> whistle.is(player.inventory().mainHand())).orElse(false)) {
      return false;
    }
    OneMind mind = PairAbility.owned(OneMind.ID, OneMind.class);
    return mind != null && mind.isEnabled() && mind.getActiveLevel(player) > 0;
  }

  private record Recall(LivingRef pet, Loc from) {
  }

  @ConfigDescription("Beast Recall reaches farther and your pet lands with a Windburst that clears mobs off you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest pet the recall brings back at levels 1, 2 and 3, in blocks.", impact = "Higher values recall farther pets.")
    double[] reachByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Distance in blocks within which the recalled pet counts as already beside you.", impact = "Lower values move more pets yourself.")
    double landedWithin = 4D;
    @ConfigDoc(value = "Radius of the landing Windburst, in blocks.", impact = "Higher values push more mobs away.")
    double burstRadius = 4D;
    @ConfigDoc(value = "Outward push of the Windburst.", impact = "Higher values throw mobs farther.")
    double burstStrength = 1.1D;
    @ConfigDoc(value = "Upward lift of the Windburst.", impact = "Higher values toss mobs higher.")
    double burstLift = 0.4D;
    @ConfigDoc(value = "Hop the landing pet makes.", impact = "Higher values bounce the pet higher.")
    double petHop = 0.35D;
  }
}
