package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Discovery, third ability: a thrown trident hit adds your banked Field Notes bonus for the species
 * several times over, and the first thrown hit on a studied creature in each fight is a critical hit.
 */
public final class TaughtTines extends PairAbility<TaughtTines.Config> {
  private final Map<UUID, Map<UUID, Long>> lastHits = playerState();

  public TaughtTines(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().multiplierByLevel, level), 1), 1);
    statLore(v, "x" + Format.f(getConfig().criticalMultiplier, 1), 2);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef target) || target instanceof PlayerRef
        || getActiveLevel(player) <= 0 || !canDamageTarget(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    PlayerRef player = use.player();
    DiscoveryFieldNotes notes = owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    if (e == null || target == null || notes == null) {
      return Outcome.MISSED;
    }
    double banked = notes.bonus(player, target.type());
    if (banked <= 0D) {
      return Outcome.MISSED;
    }
    boolean critical = firstThrownHit(player, target);
    double damage = e.damage() + banked * Math.max(0D, byLevel(getConfig().multiplierByLevel, use.level()) - 1D);
    e.setDamage(critical ? damage * getConfig().criticalMultiplier : damage);
    cue(target.location().add(0D, target.height() * 0.6D, 0D),
        new FxCue(SeaborneDeclarations.Cues.TAUGHT_TINES, FxArgs.builder().flag("critical", critical).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          fallback.particle(Particles.ENCHANT, critical ? 14 : 6, 0D, 0D, 0D, 0.4D, 0.2D);
          if (critical) {
            fallback.sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.8F, 1.1F);
          }
        });
    addStat(player, "seaborne.taught-tines.hits", 1);
    return Outcome.QUIET;
  }

  /** Whether this is the first thrown hit on the target in a fight: none in the memory window before it. */
  private boolean firstThrownHit(PlayerRef player, LivingRef target) {
    long now = AdaptApi.clock().millis();
    long memory = getConfig().criticalMemoryMillis;
    Map<UUID, Long> hits = lastHits.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    hits.values().removeIf((Long at) -> now - at >= memory);
    Long previous = hits.put(target.uuid(), now);
    return previous == null;
  }

  @ConfigDescription("Thrown tridents deal your Field Notes bonus several times over against every species you have studied, and the first throw at one each fight is a critical hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Times your banked Field Notes bonus a thrown trident deals in all against a studied species, Field Notes' own share included, at levels 1, 2 and 3.", impact = "Higher values make studied creatures take more trident damage.")
    double[] multiplierByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Damage multiplier of the first thrown hit on a studied creature in a fight.", impact = "Higher values make the opening throw hit harder.")
    double criticalMultiplier = 1.5D;
    @ConfigDoc(value = "Time without a thrown hit on a creature after which its next thrown hit is critical again, in milliseconds.", impact = "Higher values make the critical rarer against a creature you keep fighting.")
    long criticalMemoryMillis = 30_000L;
  }
}
