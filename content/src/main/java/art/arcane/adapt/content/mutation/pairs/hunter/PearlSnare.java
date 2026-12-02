package art.arcane.adapt.content.mutation.pairs.hunter;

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
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Hunter leading Rift, third ability: a mob caught in your snare is tagged, so your next ender pearl moves it to
 * where the pearl lands.
 */
public final class PearlSnare extends PairAbility<PearlSnare.Config> {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private final Map<UUID, Tag> tags = playerState();
  private final BiConsumer<PlayerRef, LivingRef> listener = this::caught;

  public PearlSnare(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_pearl"));
    HunterSnares.CATCH_LISTENERS.add(listener);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().tagMillisByLevel, level), 0), 1);
  }

  private void caught(PlayerRef owner, LivingRef caught) {
    int level = getActiveLevel(owner);
    if (level > 0) {
      long millis = byLevel(getConfig().tagMillisByLevel, level);
      tags.put(owner.uuid(), new Tag(caught.uuid(), System.currentTimeMillis() + millis));
      HunterFidelity.outline(owner, "pearl-tag", caught, new Rgb(140, 60, 200), (int) Math.max(1L, millis / 50L));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    if (e.isCancelled() || !ENDER_PEARL.equals(e.projectile().type()) || !(e.projectile().shooter() instanceof PlayerRef player)) {
      return;
    }
    Tag tag = tags.remove(player.uuid());
    EntityRef tagged = tag == null || tag.until() < System.currentTimeMillis() ? null : AdaptApi.platform().host().entity(tag.mob());
    if (tagged != null && tagged.isValid() && !tagged.isDead() && getActiveLevel(player) > 0) {
      fire(player, null, e.projectile().location(), false, tagged);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef tagged = context(EntityRef.class);
    if (tagged == null || use.at() == null || !tagged.location().sameWorld(use.at())) {
      return Outcome.MISSED;
    }
    cue(tagged.location(), FxCue.of(HunterFidelity.CUE_PEARL_SNARE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter.burst(Particles.PORTAL, 12, 0.4D));
    tagged.teleport(use.at().withRotation(tagged.location().yaw(), tagged.location().pitch()), TeleportCause.PLUGIN);
    cue(use.at(), FxCue.of(HunterPairCues.PEARL_ARRIVE), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter emitter) -> {
    });
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    tags.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    HunterSnares.CATCH_LISTENERS.remove(listener);
    super.unregister();
  }

  private record Tag(UUID mob, long until) {
  }

  @ConfigDescription("A snared mob is tagged; your next ender pearl moves it to where the pearl lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the tag lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give you longer to throw.")
    long[] tagMillisByLevel = {10_000L, 20_000L, 30_000L};
  }
}
