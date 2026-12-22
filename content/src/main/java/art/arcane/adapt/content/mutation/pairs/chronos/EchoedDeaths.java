package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Trag'oul, first ability: a Second Chance rewind replays the kills of the last seconds, each corpse's
 * Corpse Explosion going off again where it fell, weaker, the moment you land.
 */
public final class EchoedDeaths extends RecallKit<EchoedDeaths.Config> {
  private static final Id CUE = Id.adapt("chronos/echoed_deaths");
  private static final Id BONE_BLOCK = Id.minecraft("bone_block");

  private static final int MAX_KILLS = 16;
  private static final int MAX_TARGETS = 12;
  private static final long KEEP_MILLIS = 10_000L;
  private static final int GHOST_TICKS = 8;
  private final Map<UUID, Deque<Kill>> kills = new ConcurrentHashMap<>();

  public EchoedDeaths(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wither_rose"));
  }

  private record Kill(long at, Loc where, double maxHealth, double width, double height) {
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().damageByLevel, level), 0), 2);
    statLore(v, byLevel(getConfig().explosionsByLevel, level), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef killer = victim.killer();
    if (killer == null || victim instanceof PlayerRef || getActiveLevel(killer) <= 0 || GolemKillCredit.isGolemKill(victim)) {
      return;
    }
    long now = System.currentTimeMillis();
    Deque<Kill> log = kills.computeIfAbsent(killer.uuid(), (UUID id) -> new ArrayDeque<>());
    synchronized (log) {
      log.addLast(new Kill(now, victim.location(), victim.maxHealth(), victim.width(), victim.height()));
      while (log.size() > MAX_KILLS || now - log.peekFirst().at() > KEEP_MILLIS) {
        log.removeFirst();
      }
    }
  }

  @Override
  protected void arrived(PlayerRef player, Recall recall) {
    fire(player, null, player.location(), false, recall);
  }

  @Override
  protected void forget(UUID player) {
    kills.remove(player);
  }

  @Override
  public Outcome run(BlockUse use) {
    Recall recall = context(Recall.class);
    TragoulCorpseExplosion explosion = owned(TragoulCorpseExplosion.ID, TragoulCorpseExplosion.class);
    if (recall == null || explosion == null || !explosion.isEnabled()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<Kill> echoes = recent(player.uuid(), recall.castAt() - byLevel(getConfig().windowMillisByLevel, use.level()),
        recall.castAt(), byLevel(getConfig().explosionsByLevel, use.level()));
    if (echoes.isEmpty()) {
      return Outcome.MISSED;
    }
    int corpseLevel = Math.max(1, Mutations.level(explosion, (Adaptation<?> adaptation) -> adaptation.getActiveLevel(player)));
    double radius = explosion.getRadius(corpseLevel);
    double share = byLevel(getConfig().damageByLevel, use.level());
    for (Kill kill : echoes) {
      double damage = explosion.getNovaDamage(corpseLevel, kill.maxHealth()) * share;
      boolean ghost = ChronosFidelity.box(player, "echoed-death-" + kill.at(),
          kill.where().add(-kill.width() / 2D, 0D, -kill.width() / 2D), new Vec3(kill.width(), kill.height(), kill.width()),
          ChronosFidelity.CHRONO, GHOST_TICKS);
      if (ghost) {
        ChronosFidelity.accent(this, kill.where().add(0D, kill.height() * 0.5D, 0D), ChronosCues.DEJAVU, FxArgs.EMPTY,
            player);
      }
      AdaptApi.scheduler().runAt(kill.where(), () -> detonate(player, kill.where(), radius, damage),
          ghost ? GHOST_TICKS : 0L);
    }
    return Outcome.INSTANT;
  }

  private List<Kill> recent(UUID player, long from, long to, int limit) {
    List<Kill> found = new ArrayList<>();
    Deque<Kill> log = kills.get(player);
    if (log == null) {
      return found;
    }
    synchronized (log) {
      Iterator<Kill> newest = log.descendingIterator();
      while (newest.hasNext() && found.size() < limit) {
        Kill kill = newest.next();
        if (kill.at() >= from && kill.at() <= to) {
          found.add(kill);
          newest.remove();
        }
      }
    }
    return found;
  }

  private void detonate(PlayerRef player, Loc where, double radius, double damage) {
    if (!player.isOnline() || where.world() == null) {
      return;
    }
    cue(where.add(0D, 0.5D, 0D), new FxCue(CUE, FxArgs.builder().number("radius", radius).build()), FxPriority.GAMEPLAY,
        FxKind.FUNCTIONAL, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.dust(SkillMaterial.TRAGOUL_BLOOD, 1.0F), 10, 0, 0, 0, radius * 0.3D, 0.02D)
        .particle(ChronosCues.crack(BONE_BLOCK), 6, 0, 0, 0, radius * 0.2D, 0.05D)
        .sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.6F, 0.65F)
        .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.4F, 1.0F));
    int hit = 0;
    for (EntityRef entity : where.world().nearbyEntities(where.position(), radius, radius, radius)) {
      if (hit >= MAX_TARGETS) {
        return;
      }
      if (!(entity instanceof LivingRef target) || target instanceof PlayerRef || !target.has(EntityTrait.ENEMY)
          || target.isDead() || !AdaptationDamageTargets.allows(target, false) || isProtectedFriendly(player, target)
          || !canPVE(player, target)) {
        continue;
      }
      target.setNoDamageTicks(0);
      target.damage(damage, player);
      hit++;
    }
  }

  @ConfigDescription("A Second Chance rewind sets off the Corpse Explosions of your recent kills again, weaker, where they fell.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far back before the recall kills are replayed, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values replay older kills.")
    long[] windowMillisByLevel = {4500L, 6000L, 8000L};
    @ConfigDoc(value = "Share of the Corpse Explosion damage each replay deals, at levels 1, 2 and 3.", impact = "Higher values make the replays hit harder.")
    double[] damageByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Most explosions one recall replays, newest kills first, at levels 1, 2 and 3.", impact = "Higher values replay more kills at once.")
    int[] explosionsByLevel = {3, 5, 8};
  }
}
