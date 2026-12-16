package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedArrowRecovery;
import art.arcane.adapt.content.adaptation.taming.TamingFetch;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import java.util.Set;

/** Taming leading Ranged, second ability: idle wolves fetch your arrows that missed and bring them back. */
public final class ArrowHounds extends PairAbility<ArrowHounds.Config> {
  private static final Set<Id> ARROWS = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"));
  private final WolfErrands errands = new WolfErrands();

  public ArrowHounds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
    requires(TamingFetch.ID);
    setInterval(2000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    errands.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    errands.on(e);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    errands.abort(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (PetEvents.level(TamingFetch.ID, player) <= 0) {
      return Outcome.MISSED;
    }
    double reach = byLevel(getConfig().reachByLevel, use.level());
    int sent = 0;
    for (EntityRef entity : player.nearbyEntities(reach, reach, reach)) {
      if (errands.running(player.uuid()) >= getConfig().maxTrips) {
        break;
      }
      if (!(entity instanceof ProjectileRef arrow) || !ARROWS.contains(arrow.type()) || !arrow.isInBlock()
          || !player.uuid().equals(arrow.shooterId()) || arrow.pickupRule() != ArrowPickup.ALLOWED || errands.claimed(arrow.uuid())) {
        continue;
      }
      MobRef wolf = errands.idleWolf(player, reach, arrow.location(), (MobRef candidate) -> true);
      if (wolf != null && errands.send(player, wolf, arrow.location(), arrow.uuid(), getConfig().walkSpeed, getConfig().tripMillis,
          (MobRef carrier) -> take(arrow))) {
        sent++;
      }
    }
    return sent > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private static WolfErrands.Load take(ProjectileRef arrow) {
    if (arrow.isDead() || !arrow.isInBlock() || !RangedArrowRecovery.claim(arrow)) {
      return null;
    }
    ItemRef item = arrow.item();
    ItemRef carried = item == null || item.isEmpty() ? AdaptApi.platform().host().items().create(arrow.type(), 1) : item.copyWithAmount(1);
    arrow.remove();
    return WolfErrands.stack(carried, WolfErrands.toInventory());
  }

  @ConfigDescription("Idle wolves fetch your arrows that missed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach of the fetch at levels 1, 2 and 3, in blocks.", impact = "Higher values fetch arrows from farther.")
    double[] reachByLevel = {12D, 16D, 24D};
    @ConfigDoc(value = "Walking speed of a fetching wolf.", impact = "Higher values bring things back faster.")
    double walkSpeed = 1.3D;
    @ConfigDoc(value = "Longest one trip may take before it is given up, in milliseconds.", impact = "Higher values let wolves go farther.")
    long tripMillis = 15_000L;
    @ConfigDoc(value = "Most trips running for one player at a time.", impact = "Higher values send more wolves at once.")
    int maxTrips = 3;
  }
}
