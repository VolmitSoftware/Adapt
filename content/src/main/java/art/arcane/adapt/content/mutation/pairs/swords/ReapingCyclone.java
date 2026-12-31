package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSkeletalServant;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Swords leading Trag'Oul, first ability: a creature the Crimson Cyclone slash cut and bled that dies soon after rises
 * as a Skeletal Servant for a short time.
 */
public final class ReapingCyclone extends PairAbility<ReapingCyclone.Config> {
  private static final int MAX_MARKS = 256;

  private final LungeHelpers.SlashClock slashes = new LungeHelpers.SlashClock();
  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();
  private final Map<UUID, List<MobRef>> raised = new ConcurrentHashMap<>();

  public ReapingCyclone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
    requires(TempestFlow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().servantMillisByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().servantsByLevel, level), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || !slashes.released(e, attacker)) {
      return;
    }
    long until = System.currentTimeMillis() + getConfig().killWindowMillis;
    prune();
    marks.put(combat.target().uuid(), new Mark(attacker, until));
    for (LivingRef cut : SwordsKit.around(attacker, combat.target().location(), SwordsKit.cycloneRadius(attacker))) {
      if (marks.size() >= MAX_MARKS) {
        break;
      }
      marks.put(cut.uuid(), new Mark(attacker, until));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    Mark mark = marks.remove(victim.uuid());
    if (mark == null || mark.until() < System.currentTimeMillis() || victim instanceof PlayerRef
        || TragoulSkeletalServant.isServant(victim)) {
      return;
    }
    PlayerRef player = mark.player();
    if (player.isOnline() && !player.isDead()) {
      fire(player, null, victim.location(), false, victim);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    raised.remove(id);
    slashes.forget(id);
    marks.values().removeIf((Mark mark) -> mark.player().uuid().equals(id));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = context(LivingRef.class);
    TragoulSkeletalServant servants = servants();
    if (victim == null || servants == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<MobRef> mine = raised.computeIfAbsent(player.uuid(), (UUID id) -> new CopyOnWriteArrayList<>());
    mine.removeIf((MobRef servant) -> !servant.isValid() || servant.isDead());
    if (mine.size() >= byLevel(getConfig().servantsByLevel, use.level())) {
      return Outcome.MISSED;
    }
    int ticks = (int) Math.max(1L, byLevel(getConfig().servantMillisByLevel, use.level()) / 50L);
    MobRef servant = servants.raise(player, victim.location(), Math.max(1, SwordsKit.level(player, servants)), ticks);
    cue(victim.location().add(0D, 0.5D, 0D), FxCue.of(SwordsPairCues.REAPING_CYCLONE), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .burst(Particles.SOUL, 10, 0.4D)
        .sound(Sounds.ENTITY_SKELETON_AMBIENT, 0.7F, 0.8F));
    if (servant == null) {
      return Outcome.MISSED;
    }
    FidelityKit.layer(servant, SwordsDeclarations.LAYER_SERVANT_TINGE, Rgb.of(0xA0182A), 0, ticks);
    mine.add(servant);
    return Outcome.lasting(servant, ticks);
  }

  private void prune() {
    long now = System.currentTimeMillis();
    marks.values().removeIf((Mark mark) -> mark.until() < now);
  }

  private static @Nullable TragoulSkeletalServant servants() {
    TragoulSkeletalServant servant = PairAbility.owned(TragoulSkeletalServant.ID, TragoulSkeletalServant.class);
    return servant == null || !servant.isEnabled() ? null : servant;
  }

  private record Mark(PlayerRef player, long until) {
  }

  @ConfigDescription("Creatures the crimson slash cuts and kills rise as short-lived Skeletal Servants.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a risen servant lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep servants fighting longer.")
    long[] servantMillisByLevel = {15_000L, 22_500L, 30_000L};
    @ConfigDoc(value = "Servants this ability keeps up at once at levels 1, 2 and 3.", impact = "Higher values allow a larger risen pack.")
    int[] servantsByLevel = {1, 2, 2};
    @ConfigDoc(value = "Time after the slash in which a cut creature's death raises it, in milliseconds; the slash bleed runs 5 s.", impact = "Higher values let the bleed finish more of them.")
    long killWindowMillis = 6_000L;
  }
}
