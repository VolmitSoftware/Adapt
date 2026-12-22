package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The Mastery of Storm Strike, Trident Mastery and Tidecaller: a surge soaks creatures, and lightning strikes them soaked. */
public final class Stormlord {
  public static final Id ID = Id.adapt("seaborne/stormlord");
  public static final List<Id> MEMBERS = List.of(SeaborneStormStrike.ID, SeaborneTridentMastery.ID, SeaborneTidecaller.ID);
  /** The most soaked creatures a surge draws the soak on; the rest are soaked all the same. */
  static final int DRAWN = 8;
  private static final ParticleSpec DRIP = ParticleSpec.of(Id.minecraft("dripping_water"));
  private static final Map<UUID, Soak> SOAKS = new ConcurrentHashMap<>();

  /** One creature's drawn soak: its attachment, when it began, and which scheduled end still counts. */
  private static final class Soak {
    private final FxAttach attach;
    private final long started;
    private int generation;

    private Soak(FxAttach attach, long started) {
      this.attach = attach;
      this.started = started;
    }
  }

  private Stormlord() {
  }

  /** Soaks the creatures around {@code player} after a Tidecaller surge. */
  static void surge(Adaptation<?> tidecaller, PlayerRef player) {
    if (!tidecaller.mastery(player, ID) || !(tidecaller.getSkill() instanceof SkillSeaborne seaborne)) {
      return;
    }
    double radius = seaborne.stormlordSoakRadius();
    long soakMillis = seaborne.stormlordSoakMillis();
    long now = System.currentTimeMillis();
    Vec3 center = player.location().position();
    List<LivingRef> soaked = new ArrayList<>();
    for (EntityRef entity : player.world().nearbyEntities(center, radius, radius, radius)) {
      if (entity instanceof LivingRef creature && !(creature instanceof PlayerRef)
          && creature.location().position().distanceSquared(center) <= radius * radius) {
        SeaborneWet.soak(creature.uuid(), now + soakMillis);
        soaked.add(creature);
      }
    }
    soaked.sort(Comparator.comparingDouble((LivingRef creature) -> creature.location().position().distanceSquared(center)));
    int soakTicks = (int) Math.max(1L, soakMillis / 50L);
    boolean first = true;
    for (LivingRef creature : soaked.subList(0, Math.min(DRAWN, soaked.size()))) {
      first = draw(tidecaller, player, creature, soakTicks, now, first);
    }
  }

  /** Draws the soak on {@code creature}, renewing a soak still showing; returns whether the surge's splash sound is still unplayed. */
  private static boolean draw(Adaptation<?> owner, PlayerRef player, LivingRef creature, int soakTicks, long now, boolean first) {
    UUID id = creature.uuid();
    Soak soak = SOAKS.get(id);
    if (soak != null && soak.attach.active()) {
      int elapsed = (int) ((now - soak.started) / 50L);
      soak.attach.update(args(creature, elapsed + soakTicks, false));
      schedule(creature, soak, soakTicks);
      return first;
    }
    FxAttach attach = Fx.attach(owner, creature, new FxCue(SeaborneDeclarations.Cues.STORMLORD_SOAK,
        args(creature, soakTicks, first)), FxKind.AESTHETIC, player);
    if (!attach.active()) {
      plain(owner, player, creature, soakTicks);
      return first;
    }
    Soak fresh = new Soak(attach, now);
    SOAKS.put(id, fresh);
    schedule(creature, fresh, soakTicks);
    return false;
  }

  private static FxArgs args(LivingRef creature, int ticks, boolean first) {
    return FxArgs.builder().integer("ticks", ticks).flag("first", first).number("width", creature.width())
        .number("height", creature.height()).build();
  }

  /** Ends {@code soak} after {@code ticks}, or when the creature dies or unloads; a later renewal cancels this end. */
  private static void schedule(LivingRef creature, Soak soak, int ticks) {
    int generation = ++soak.generation;
    UUID id = creature.uuid();
    Runnable finish = () -> {
      if (soak.generation == generation && SOAKS.remove(id, soak)) {
        soak.attach.end();
      }
    };
    Runnable gone = () -> {
      if (SOAKS.remove(id, soak)) {
        soak.attach.end();
      }
    };
    if (!AdaptApi.scheduler().runEntity(creature, finish, ticks, gone)) {
      gone.run();
    }
  }

  private static void plain(Adaptation<?> owner, PlayerRef player, LivingRef creature, int ticks) {
    FxTimeline.follow(owner, creature, FxKind.AESTHETIC, player).duration(ticks).frame((FxEmitter fx, int tick, double progress) -> {
      if (tick == 0) {
        fx.particle(Particles.SPLASH, 6, 0D, 0.1D, 0D, creature.width() * 0.5D, 0.05D);
      }
      if (tick % 8 == 0) {
        fx.particle(DRIP, 1, 0D, creature.height() * 0.4D, 0D, creature.width() * 0.5D, 0D);
      }
    }).start();
  }

  /** Whether {@code attacker}'s Storm Strike works on {@code target} because a surge soaked it. */
  static boolean soaked(Adaptation<?> stormStrike, PlayerRef attacker, LivingRef target) {
    return SeaborneWet.soaked(target.uuid()) && stormStrike.mastery(attacker, ID);
  }
}
