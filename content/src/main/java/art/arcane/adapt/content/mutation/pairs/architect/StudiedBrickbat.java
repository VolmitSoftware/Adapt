package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectFlyIns;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Architect leading Discovery, third ability: a Brickbat that kills a species new to your Field Notes drops extra rolls
 * of its loot. Field Notes' own species bonus already rides on every Brickbat hit.
 */
public final class StudiedBrickbat extends PairAbility<StudiedBrickbat.Config> {
  private final BrickbatHits hits = new BrickbatHits();
  private final Map<UUID, Long> brickedAt = new ConcurrentHashMap<>();

  public StudiedBrickbat(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(DiscoveryFieldNotes.ID);
    BrickbatHits.onModded(Id.adapt("architect/studied_brickbat"), this::seen);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraRollsByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    seen(BrickbatHits.of(e));
  }

  private void seen(@Nullable BrickbatHits.Throw hit) {
    if (hit != null && hit.target() != null && getActiveLevel(hit.thrower()) > 0) {
      hits.expect(hit);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    BrickbatHits.Throw hit = hits.landing(e);
    if (hit != null && hit.target() != null && !e.isCancelled()) {
      if (brickedAt.size() > 512) {
        brickedAt.clear();
      }
      brickedAt.put(hit.target().uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    Long at = brickedAt.remove(victim.uuid());
    PlayerRef killer = e.killer();
    if (at == null || killer == null || System.currentTimeMillis() - at > 1000L || getActiveLevel(killer) <= 0) {
      return;
    }
    DiscoveryFieldNotes notes = owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    if (notes != null && Parents.level(notes, killer) > 0
        && SpeciesNotes.bankedBonus(notes.getPlayer(killer), victim.type(), Double.MAX_VALUE) <= 0D) {
      fire(killer, null, victim.location(), Mutations.farmed(killer, victim), e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    hits.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    double rolls = byLevel(getConfig().extraRollsByLevel, use.level());
    int whole = (int) Math.floor(rolls);
    if (ThreadLocalRandom.current().nextDouble() < rolls - whole) {
      whole++;
    }
    for (int roll = 0; roll < whole; roll++) {
      List<ItemRef> loot = AdaptApi.platform().host().animals().rollLoot(e.entity(), use.player(), 0F,
          ThreadLocalRandom.current());
      e.drops().addAll(loot);
      for (ItemRef item : loot) {
        ArchitectFlyIns.toPlayer(item, e.entity().location(), use.player());
      }
    }
    if (whole <= 0) {
      return Outcome.MISSED;
    }
    cue(e.entity().location(), FxCue.of(ArchitectDeclarations.Cues.FIELD_NOTES), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback.burst(Particles.ENCHANT, 12, 0.6D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Brickbat kill of a species new to your Field Notes drops extra loot.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra loot rolls at levels 1, 2 and 3; a fraction is the chance of one more.", impact = "Higher values drop more from new species.")
    double[] extraRollsByLevel = {0.5D, 1D, 1.5D};
  }
}
