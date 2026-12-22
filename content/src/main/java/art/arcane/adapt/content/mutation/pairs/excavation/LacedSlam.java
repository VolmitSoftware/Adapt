package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.BrewingDoses;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.Slams;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Brewing, first ability: a slam carries the potion Brewing Fuel reads. Every target on the line
 * gets its effects stretched by the level, and the line lingers, dosing whoever stands in it each second with a
 * quarter of that. A beneficial potion doses the slammer and allies on the line instead. Each slam spends a quarter.
 */
public final class LacedSlam extends PairAbility<LacedSlam.Config> {
  private static final String ROUTE = "excavation/laced_slam";
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private static final int SECOND = 20;
  private static final int IMPACT_TICKS = 16;
  private final Set<TaskHandle> strips = ConcurrentHashMap.newKeySet();

  public LacedSlam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    Slams.route(ROUTE, this::slammed);
  }

  @Override
  public void unregister() {
    for (TaskHandle strip : strips) {
      strip.cancel();
    }
    strips.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().durationShareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().lingerSecondsByLevel, level) * 1000L, 0), 2);
  }

  private void slammed(Slams.Slam slam) {
    if (getActiveLevel(slam.owner()) > 0 && BrewingDoses.find(slam.owner()) != null) {
      fire(slam.owner(), null, slam.origin(), false, slam);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Slams.Slam slam = context(Slams.Slam.class);
    PlayerRef owner = use.player();
    BrewingDoses.Dose dose = slam == null ? null : BrewingDoses.find(owner);
    if (dose == null || dose.effects().isEmpty()) {
      return Outcome.MISSED;
    }
    List<EffectInstance> brewed = List.copyOf(dose.effects());
    BrewingDoses.take(owner, dose);
    double share = byLevel(getConfig().durationShareByLevel, use.level());
    List<EffectInstance> full = stretched(brewed, share, false);
    List<EffectInstance> lingering = stretched(brewed, share * getConfig().lingerShare, true);
    boolean helpful = Brews.allHelpful(brewed);
    int dosed = 0;
    if (helpful) {
      Brews.apply(owner, full, null);
      dosed++;
      for (LivingRef ally : onLine(slam, true)) {
        Brews.apply(ally, full, null);
        dosed++;
      }
    } else {
      for (LivingRef target : slam.hit()) {
        if (target.isValid() && !target.isDead() && !TargetRules.isAlly(owner, target)) {
          Brews.dose(this, owner, target, full);
          dosed++;
        }
      }
    }
    Rgb colour = BrewFx.color(brewed);
    int lingerTicks = byLevel(getConfig().lingerSecondsByLevel, use.level()) * SECOND;
    cue(owner, slam, colour, false, IMPACT_TICKS, dosed);
    if (!lingering.isEmpty()) {
      linger(owner, slam, lingering, helpful, colour, lingerTicks);
    }
    return Outcome.QUIET;
  }

  /** Doses whoever stands on the slam line once a second until it dries. */
  private void linger(PlayerRef owner, Slams.Slam slam, List<EffectInstance> lingering, boolean helpful, Rgb colour,
                      int lingerTicks) {
    int[] left = {lingerTicks / SECOND};
    TaskHandle[] handle = new TaskHandle[1];
    handle[0] = AdaptApi.scheduler().repeatAt(slam.origin(), () -> {
      if (left[0]-- <= 0 || !owner.isOnline()) {
        handle[0].cancel();
        strips.remove(handle[0]);
        return;
      }
      if (helpful && inStrip(slam, owner.location().position())) {
        Brews.apply(owner, lingering, null);
      }
      for (LivingRef target : onLine(slam, helpful)) {
        if (helpful) {
          Brews.apply(target, lingering, null);
        } else {
          Brews.dose(this, owner, target, lingering);
        }
      }
      cue(owner, slam, colour, true, SECOND, 0);
    }, SECOND, SECOND);
    if (!handle[0].isCancelled()) {
      strips.add(handle[0]);
    }
  }

  /** Living things on the slam line: the slammer's allies when {@code allies}, everything else otherwise. */
  private List<LivingRef> onLine(Slams.Slam slam, boolean allies) {
    PlayerRef owner = slam.owner();
    Vec3 start = slam.origin().position();
    Vec3 middle = start.add(slam.direction().multiply(slam.length() / 2D));
    double reach = (slam.length() / 2D) + slam.halfWidth();
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : slam.origin().world().nearbyEntities(middle, reach, getConfig().stripHeight, reach)) {
      if (entity instanceof LivingRef living && living.isValid() && !living.isDead()
          && !living.uuid().equals(owner.uuid()) && inStrip(slam, living.location().position())
          && TargetRules.isAlly(owner, living) == allies && AdaptApi.scheduler().owns(living)) {
        found.add(living);
      }
    }
    return found;
  }

  private boolean inStrip(Slams.Slam slam, Vec3 at) {
    Vec3 start = slam.origin().position();
    Vec3 direction = slam.direction();
    double dx = at.x() - start.x();
    double dz = at.z() - start.z();
    double along = (dx * direction.x()) + (dz * direction.z());
    double across = Math.abs((dx * direction.z()) - (dz * direction.x()));
    return along >= 0D && along <= slam.length() + 0.5D && across <= slam.halfWidth()
        && Math.abs(at.y() - start.y()) <= getConfig().stripHeight;
  }

  /** The brew stretched by {@code share}; the lingering copy leaves out instant effects, which have no length. */
  private static List<EffectInstance> stretched(List<EffectInstance> brewed, double share, boolean lingering) {
    List<EffectInstance> out = new ArrayList<>(brewed.size());
    for (EffectInstance effect : brewed) {
      boolean instant = Brews.instant(effect.type());
      if (lingering && (instant || effect.isInfinite())) {
        continue;
      }
      out.add(Brews.stretched(effect, share));
    }
    return out;
  }

  private void cue(PlayerRef owner, Slams.Slam slam, Rgb colour, boolean strip, int ticks, int dosed) {
    Loc at = slam.origin();
    Vec3 direction = slam.direction();
    int length = slam.length();
    double half = slam.halfWidth();
    ExcavationFidelity.cue(this, at, "laced_slam", FxArgs.builder().color("tint", colour).vector("direction", direction)
            .integer("length", length).number("half", half).integer("ticks", ticks).integer("hits", dosed)
            .flag("strip", strip).build(), strip ? FxPriority.AMBIENT : FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> {
          for (int step = 0; step <= length; step += 2) {
            Vec3 offset = direction.multiply(step);
            fx.particle(BrewFx.swirl(colour), strip ? 2 : 4, offset.x(), 0.3D, offset.z(), half / 2D, 0.05D);
          }
          if (!strip) {
            fx.sound(SPLASH_BREAK, 0.7F, 0.9F);
          }
        });
  }

  @ConfigDescription("Your slam carries the potion you hold to everything it hits and leaves a lingering strip.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the potion's duration a slam target gets at levels 1, 2 and 3.", impact = "Higher values make each dose last longer.")
    double[] durationShareByLevel = {1D, 1.25D, 1.5D};
    @ConfigDoc(value = "Seconds the slam line lingers at levels 1, 2 and 3.", impact = "Higher values keep the strip dosing longer.")
    int[] lingerSecondsByLevel = {3, 4, 5};
    @ConfigDoc(value = "Share of a slam target's dose the strip gives each second.", impact = "Higher values make standing in the strip worse or better.")
    double lingerShare = 0.25D;
    @ConfigDoc(value = "Blocks above or below the slam line the strip reaches.", impact = "Higher values catch creatures on uneven ground.")
    double stripHeight = 1.5D;
  }
}
