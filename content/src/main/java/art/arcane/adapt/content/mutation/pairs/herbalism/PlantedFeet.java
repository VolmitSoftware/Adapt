package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFlights;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Unarmed, third ability: standing on farmland, grass or moss roots you, so knockback barely moves
 * you and a Disarm cannot take your off hand.
 */
public final class PlantedFeet extends PairAbility<PlantedFeet.Config> {
  private static final long BRACE_SPACING_MILLIS = 500L;
  private static final Id ROOTED_DIRT = Id.minecraft("rooted_dirt");
  static final FlyInSpec RETURN = new FlyInSpec(1, 6, 0.4D, null).endingAt(FlyInSpec.FlightEnd.OFF_HAND);
  private final Map<UUID, ItemRef> guarded = new ConcurrentHashMap<>();
  private final Map<UUID, Long> braced = new ConcurrentHashMap<>();

  public PlantedFeet(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("moss_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().resistanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityKnockbackEvent e) {
    if (e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0 && HerbalismParts.onSoil(player)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void before(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0 || !HerbalismParts.onSoil(player)) {
      return;
    }
    ItemRef off = player.inventory().offHand();
    if (off != null && !off.isEmpty()) {
      guarded.put(player.uuid(), off.copy());
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void after(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player)) {
      return;
    }
    ItemRef kept = guarded.remove(player.uuid());
    ItemRef off = player.inventory().offHand();
    if (kept == null || (off != null && !off.isEmpty())) {
      return;
    }
    for (EntityRef entity : player.nearbyEntities(2D, 2D, 2D)) {
      if (entity instanceof ItemEntityRef dropped && dropped.isValid() && dropped.item().isSimilar(kept)
          && dropped.item().amount() == kept.amount()) {
        HerbalismFlights.fly(this, player, kept.copy(), dropped.location(), player, RETURN);
        dropped.remove();
        player.inventory().setOffHand(kept);
        HerbalismFidelity.cue(this, player.location(), "planted_grip", FxArgs.builder().vector("direction", player.location().direction()).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
            (FxEmitter fx) -> fx
                .particle(Particles.COMPOSTER, 6, 0, 0.2D, 0, 0.3D, 0.02D));
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityKnockbackEvent e = context(EntityKnockbackEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    Vec3 knockback = e.knockback();
    e.setKnockback(knockback.multiply(1D - byLevel(getConfig().resistanceByLevel, use.level())));
    PlayerRef player = use.player();
    long now = System.currentTimeMillis();
    Long last = braced.get(player.uuid());
    if (last == null || now - last >= BRACE_SPACING_MILLIS) {
      braced.put(player.uuid(), now);
      braceFx(player, knockback);
    }
    return Outcome.INSTANT;
  }

  /** A root grows out on the side the hit pushes toward and a linen wrap tightens round the shin. */
  private void braceFx(PlayerRef player, Vec3 knockback) {
    double length = Math.hypot(knockback.x(), knockback.z());
    Vec3 push = length < 1E-6D ? player.location().direction().multiply(-1D) : knockback;
    double flat = Math.max(1E-6D, Math.hypot(push.x(), push.z()));
    Vec3 along = new Vec3(push.x() / flat, 0D, push.z() / flat);
    HerbalismFidelity.cue(this, player.location(), "planted_feet",
        FxArgs.builder().vector("direction", along.multiply(-1D)).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(ROOTED_DIRT)), 4,
                along.x() * 0.2D, 0.05D, along.z() * 0.2D, 0.1D, 0D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_PLACE, 0.3F, 0.8F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    braced.remove(e.player().uuid());
    guarded.remove(e.player().uuid());
  }

  @ConfigDescription("On farmland, grass or moss, knockback barely moves you and a Disarm cannot take your off hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of knockback taken away at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values keep you planted more firmly.")
    double[] resistanceByLevel = {0.3D, 0.5D, 0.7D};
  }
}
