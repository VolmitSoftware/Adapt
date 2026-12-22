package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Chronos leading Brewing, second ability: splash or lingering potions you throw into your own Frozen Moment field
 * shatter on it and steep it, up to a few different potions per field. Every pulse the field doses each mob it pins
 * with every steeped potion one strength higher, Harming and Healing hit again up to a per-field count, and helpful
 * effects hold on you and your allies inside. The bubble freezes every projectile, the owner's bottles included, so a
 * watch per field looks for them inside the field or hanging in a thin band past the rim.
 */
public final class SteepedBomb extends PairAbility<SteepedBomb.Config> {
  private static final Set<Id> POTIONS = Set.of(Id.minecraft("splash_potion"), Id.minecraft("lingering_potion"));
  private static final double RIM_MARGIN = 1.0D;
  private static final Rgb HARMFUL_TINT = new Rgb(120, 70, 150);
  private static final Rgb HELPFUL_TINT = new Rgb(230, 120, 170);
  public static final Id CATCH = Id.adapt("chronos/steeped_bomb");
  public static final Id PULSE = Id.adapt("chronos/steeped_bomb_pulse");
  private static final Id GLASS = Id.minecraft("glass");
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");
  private static final Id MAGIC = Id.minecraft("magic");
  private static final List<DoseListener> DOSES = new CopyOnWriteArrayList<>();

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, this::opened);

  public SteepedBomb(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cauldron"));
    requires(ChronosStasisField.ID);
  }

  /** Hears every lasting harmful effect a pulse gives a pinned mob, with the field's owner. */
  interface DoseListener {
    void dosed(PlayerRef owner, LivingRef target, EffectInstance effect);
  }

  static Subscription onDose(DoseListener listener) {
    DOSES.add(listener);
    return () -> DOSES.remove(listener);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().steepsByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().instantPulsesByLevel, level)), 2);
  }

  private void opened(StasisKit.Field field) {
    PlayerRef owner = field == null ? null : AdaptApi.platform().host().player(field.owner());
    if (owner == null || getActiveLevel(owner) <= 0) {
      return;
    }
    Steeping steeping = new Steeping(field, owner, getActiveLevel(owner));
    steeping.watch = AdaptApi.scheduler().repeatAt(field.center(), steeping::look, 0L, 1L);
    field.onEnd(steeping::stop);
  }

  private record Steep(Steeping steeping, ProjectileRef potion) {
  }

  /** One potion steeped into a field: its effects and whether Aged Proof already raised it. */
  private record Steeped(String key, List<EffectInstance> effects, boolean aged, Rgb colour) {
  }

  /** The potions steeped into one field, the watch for more bottles and the pulse that doses the field. */
  private final class Steeping {
    private final StasisKit.Field field;
    private final PlayerRef owner;
    private final int level;
    private final List<Steeped> steeped = new CopyOnWriteArrayList<>();
    private volatile TaskHandle watch;
    private volatile TaskHandle pulse;
    private volatile boolean stopped;
    private int instantPulses;

    private Steeping(StasisKit.Field field, PlayerRef owner, int level) {
      this.field = field;
      this.owner = owner;
      this.level = level;
    }

    private boolean full() {
      return steeped.size() >= byLevel(getConfig().steepsByLevel, level);
    }

    private boolean has(String key) {
      return steeped.stream().anyMatch((Steeped held) -> held.key().equals(key));
    }

    private void look() {
      if (stopped) {
        return;
      }
      if (field.ended() || !owner.isOnline()) {
        stop();
        return;
      }
      Loc center = field.center();
      double reach = field.radius() + RIM_MARGIN;
      for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), reach, reach, reach),
          (EntityRef candidate) -> candidate instanceof ProjectileRef)) {
        if (full()) {
          cancel(watch);
          return;
        }
        if (entity instanceof ProjectileRef potion && thrownBottle(potion, center, reach) && !has(key(potion.item()))) {
          fire(owner, null, potion.location(), false, new Steep(this, potion));
        }
      }
    }

    private boolean thrownBottle(ProjectileRef potion, Loc center, double reach) {
      return POTIONS.contains(potion.type()) && owner.uuid().equals(potion.shooterId()) && potion.isValid()
          && !potion.isDead() && AdaptApi.scheduler().owns(potion) && potion.location().sameWorld(center)
          && potion.location().distanceSquared(center) <= reach * reach && !effects(potion.item()).isEmpty();
    }

    private void add(Steeped potion) {
      steeped.add(potion);
      if (pulse == null) {
        pulse = AdaptApi.scheduler().repeatAt(field.center(), this::pulse, 0L, Math.max(1L, getConfig().pulseTicks));
      }
    }

    private void pulse() {
      if (stopped || field.ended() || !owner.isOnline()) {
        stop();
        return;
      }
      boolean instants = instantPulses < byLevel(getConfig().instantPulsesByLevel, level);
      boolean usedInstant = false;
      for (LivingRef living : StasisKit.pinned(SteepedBomb.this, field, StasisKit.MAX_PINNED)) {
        if (!canPVE(owner, living.location()) || !TargetRules.harmable(SteepedBomb.this, owner, living)) {
          continue;
        }
        for (Steeped potion : steeped) {
          usedInstant |= dose(owner, living, potion, instants);
        }
      }
      if (usedInstant) {
        instantPulses++;
      }
      for (PlayerRef ally : alliesInside()) {
        for (Steeped potion : steeped) {
          for (EffectInstance effect : potion.effects()) {
            if (!harmful(effect.type()) && !Brews.instant(effect.type())) {
              ally.addEffect(EffectInstance.of(effect.type(), getConfig().pulseTicks + getConfig().helpfulOverlapTicks,
                  raised(effect, potion.aged())));
            }
          }
        }
      }
      int index = 0;
      for (Steeped potion : steeped) {
        pulseFx(field, owner, potion.colour(), index++ == 0);
      }
    }

    private List<PlayerRef> alliesInside() {
      List<PlayerRef> inside = new ArrayList<>();
      Loc center = field.center();
      double radius = field.radius();
      for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
          (EntityRef candidate) -> candidate instanceof PlayerRef)) {
        if (entity instanceof PlayerRef player && field.contains(player.location()) && !player.isDead()
            && TargetRules.isAlly(owner, player)) {
          inside.add(player);
        }
      }
      return inside;
    }

    private void stop() {
      stopped = true;
      cancel(watch);
      cancel(pulse);
    }
  }

  private static void cancel(@Nullable TaskHandle task) {
    if (task != null) {
      task.cancel();
    }
  }

  /** Gives {@code living} one steeped potion's harmful share; true when an instant effect landed. */
  private boolean dose(PlayerRef owner, LivingRef living, Steeped potion, boolean instants) {
    boolean instantLanded = false;
    double share = byLevel(getConfig().instantShareByLevel, getActiveLevel(owner));
    for (EffectInstance effect : potion.effects()) {
      Id type = effect.type();
      if (INSTANT_DAMAGE.equals(type) || INSTANT_HEALTH.equals(type)) {
        boolean undead = living.has(EntityTrait.UNDEAD);
        if (instants && undead == INSTANT_HEALTH.equals(type)) {
          AbilityDamage.dealAs(living, share * (6 << Math.min(4, effect.amplifier())), MAGIC, owner);
          instantLanded = true;
        }
      } else if (harmful(type) && !Brews.instant(type)) {
        EffectInstance given = EffectInstance.of(type, effect.durationTicks(), raised(effect, potion.aged()));
        living.addEffect(given);
        for (DoseListener listener : DOSES) {
          listener.dosed(owner, living, given);
        }
      }
    }
    return instantLanded;
  }

  /** One level above the potion's own, unless Aged Proof already raised it. */
  static int raised(EffectInstance effect, boolean aged) {
    return aged ? effect.amplifier() : effect.amplifier() + 1;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Steep caught = context(Steep.class);
    if (caught == null || caught.steeping().field.ended() || caught.steeping().full()) {
      return Outcome.MISSED;
    }
    Steeping steeping = caught.steeping();
    ProjectileRef potion = caught.potion();
    ItemRef item = !potion.isValid() || potion.isDead() || !AdaptApi.scheduler().owns(potion) ? null : potion.item();
    List<EffectInstance> effects = effects(item);
    String key = key(item);
    if (effects.isEmpty() || steeping.has(key)) {
      return Outcome.MISSED;
    }
    FrozenMoment moment = StasisKit.frozenMoment();
    if (moment != null) {
      moment.stasis.forgetProjectile(potion.uuid());
    }
    Rgb colour = colour(item, effects);
    catchFx(potion, steeping.field.center(), use.player(), colour);
    potion.remove();
    if (steeping.steeped.isEmpty()) {
      dome(steeping.field, use.player(), colour);
    }
    steeping.add(new Steeped(key, effects, AgedProof.aged(item), colour));
    return Outcome.lasting(use.player(), steeping.field.ticks());
  }

  /** The bottle breaks where the field caught it, splashing on toward the field's middle. */
  private void catchFx(ProjectileRef potion, Loc center, PlayerRef player, Rgb colour) {
    Loc at = potion.location();
    Vec3 way = center.position().subtract(at.position()).withY(0.0D);
    FxArgs args = FxArgs.builder().color("color", colour).vector("direction", way.lengthSquared() < 1.0E-6D ? Vec3.ZERO
        : way.normalize()).build();
    ChronosCues.play(this, at, CATCH, args, player, (FxEmitter fx) -> fx
        .particle(ChronosCues.crack(GLASS), 6, 0, 0.15D, 0, 0.1D, 0)
        .particle(Particles.dust(colour, 0.9F), 4, 0, 0.2D, 0, 0.1D, 0)
        .particle(ChronosCues.fallingSand(), 3, 0, 0.1D, 0, 0.1D, 0)
        .sound(SPLASH_BREAK, 0.6F, 1.0F)
        .sound(Sounds.BLOCK_SAND_STEP, 0.3F, 1.2F));
  }

  /** A thin ring of the potion's colour sweeps in from the rim; the first ring of a pulse carries the soft splash. */
  private void pulseFx(StasisKit.Field field, PlayerRef player, Rgb colour, boolean sound) {
    Loc center = field.center();
    double radius = field.radius();
    FxArgs args = FxArgs.builder().color("color", colour).number("radius", radius).flag("sound", sound).build();
    ChronosCues.play(this, center, PULSE, args, player, (FxEmitter fx) -> {
      fx.particle(Particles.dust(colour, 0.8F), 12, 0D, 0.1D, 0D, radius * 0.7D, 0D);
      if (sound) {
        fx.sound(SPLASH_BREAK, 0.25F, 1.3F);
      }
    });
  }

  /** Where fields are real, a dome in the first potion's colour lies over the stasis field for its life. */
  private void dome(StasisKit.Field field, PlayerRef player, Rgb tint) {
    if (!FieldPort.current().available()) {
      return;
    }
    FieldSpec spec = FieldSpec.builder(AdaptIds.EntityStyles.FIELD, field.radius())
        .shape(FieldSpec.Shape.SPHERE, field.radius())
        .lifetimeTicks(field.ticks())
        .owner(player)
        .args(FxArgs.builder().id("look", AdaptIds.Cues.CHRONOS_STEEPED_FIELD).color("color", tint)
            .id("particle", AdaptParticles.CLOCK_TICK.type()).build())
        .build();
    FieldPort.current().open(field.center(), spec).ifPresent((art.arcane.adapt.api.field.Field dome) -> field.onEnd(dome::close));
  }

  /** The bottle's own colour when it names one, else a tint for what it holds. */
  static Rgb colour(@Nullable ItemRef potion, List<EffectInstance> effects) {
    Rgb own = potion == null ? null : potion.potionContents().map(PotionContents::color).orElse(null);
    if (own != null) {
      return own;
    }
    return effects.stream().anyMatch((EffectInstance effect) -> harmful(effect.type())) ? HARMFUL_TINT : HELPFUL_TINT;
  }

  private static boolean harmful(Id type) {
    return WatchKit.HARMFUL.contains(type) || Brews.harmful(type);
  }

  /** Two bottles with the same effects at the same levels are the same potion. */
  private static String key(@Nullable ItemRef potion) {
    return effects(potion).stream().map((EffectInstance effect) -> effect.type() + "@" + effect.amplifier()).sorted()
        .collect(Collectors.joining(","));
  }

  private static List<EffectInstance> effects(@Nullable ItemRef potion) {
    if (potion == null || !POTIONS.contains(potion.type())) {
      return List.of();
    }
    List<EffectInstance> effects = new ArrayList<>(Brews.effects(potion));
    effects.removeIf((EffectInstance effect) -> effect.durationTicks() <= 1 && !effect.isInfinite()
        && !Brews.instant(effect.type()));
    return effects;
  }

  @ConfigDescription("Splash or lingering potions thrown into your Frozen Moment field steep it and dose every mob it pins each pulse.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Different potions one field can hold at levels 1, 2 and 3.", impact = "Higher values steep more potions into one field.")
    int[] steepsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks between the field's doses.", impact = "Lower values dose pinned mobs more often.")
    int pulseTicks = 40;
    @ConfigDoc(value = "Share of a Harming or Healing potion's value each instant pulse deals at levels 1, 2 and 3.", impact = "Higher values make instant pulses hit harder.")
    double[] instantShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Pulses per field that deal Harming or Healing at levels 1, 2 and 3.", impact = "Higher values let instant potions hit more often.")
    int[] instantPulsesByLevel = {3, 4, 5};
    @ConfigDoc(value = "Ticks a helpful effect outlasts one pulse, so it holds without gaps while you stay inside.", impact = "Higher values keep helpful effects a little after you leave.")
    int helpfulOverlapTicks = 20;
  }
}
