package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Chronos leading Brewing, second ability: a brewed potion in the off hand is steeped into the field your shard opens.
 * Harmful effects hold on the mobs it pins, helpful ones on you while you stand inside. Frozen Moment has no recipe,
 * so the off-hand potion takes the place of crafting it in.
 */
public final class SteepedBomb extends PairAbility<SteepedBomb.Config> {
  private static final Set<Id> POTIONS = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));
  private static final int PULSE_TICKS = 10;
  private static final Rgb HARMFUL_TINT = new Rgb(120, 70, 150);
  private static final Rgb HELPFUL_TINT = new Rgb(230, 120, 170);
  private static final int HOLD_TICKS = PULSE_TICKS + 10;

  private final StasisKit.FieldWatch fields = new StasisKit.FieldWatch(this, this::opened);

  public SteepedBomb(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cauldron"));
    requires(ChronosStasisField.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().strengthByLevel, level), 0), 1);
  }

  private void opened(StasisKit.Field field) {
    PlayerRef owner = field == null ? null : AdaptApi.platform().host().player(field.owner());
    if (owner != null && POTIONS.contains(owner.inventory().offHand().type())) {
      fire(owner, null, field.center(), false, field);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    fields.endAll(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    StasisKit.Field field = context(StasisKit.Field.class);
    PlayerRef player = use.player();
    ItemRef potion = player.inventory().offHand();
    List<EffectInstance> effects = field == null ? List.of() : effects(potion);
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    potion.setAmount(potion.amount() - 1);
    player.inventory().setOffHand(potion);
    List<EffectInstance> harmful = new ArrayList<>();
    List<EffectInstance> helpful = new ArrayList<>();
    double strength = byLevel(getConfig().strengthByLevel, use.level());
    for (EffectInstance effect : effects) {
      EffectInstance held = EffectInstance.of(effect.type(), HOLD_TICKS, amplifier(effect.amplifier(), strength));
      (WatchKit.HARMFUL.contains(effect.type()) ? harmful : helpful).add(held);
    }
    if (steepReal(field, player, harmful, helpful)) {
      return Outcome.lasting(player, field.ticks());
    }
    TaskHandle task = AdaptApi.scheduler().repeatAt(field.center(), () -> steep(field, player, harmful, helpful),
        0L, PULSE_TICKS);
    field.onEnd(task::cancel);
    return Outcome.lasting(player, field.ticks());
  }

  /** The amplifier at {@code strength} of a potion's level, never below level I. */
  static int amplifier(int amplifier, double strength) {
    return Math.max(0, (int) Math.round((amplifier + 1) * strength) - 1);
  }

  /**
   * Where fields are real, a potion-tinted dome lies over the stasis field and the effects ride its enter and leave
   * hooks: pinned mobs take the harmful ones, the caster the helpful ones, for as long as each stays inside.
   */
  private boolean steepReal(StasisKit.Field field, PlayerRef player, List<EffectInstance> harmful,
                            List<EffectInstance> helpful) {
    if (!FieldPort.current().available()) {
      return false;
    }
    Rgb tint = harmful.isEmpty() ? HELPFUL_TINT : HARMFUL_TINT;
    FieldSpec spec = FieldSpec.builder(AdaptIds.EntityStyles.FIELD, field.radius())
        .shape(FieldSpec.Shape.SPHERE, field.radius())
        .lifetimeTicks(field.ticks())
        .owner(player)
        .args(FxArgs.builder().id("look", AdaptIds.Cues.CHRONOS_STEEPED_FIELD).color("color", tint)
            .id("particle", AdaptParticles.CLOCK_TICK.type()).build())
        .onEnter((Field dome, EntityRef entity) -> {
          int left = Math.max(1, field.ticks());
          if (entity.uuid().equals(player.uuid())) {
            helpful.forEach((EffectInstance effect) -> player.addEffect(EffectInstance.of(effect.type(), left,
                effect.amplifier())));
          } else if (entity instanceof LivingRef living && StasisKit.holds(this, field, living)
              && canPVE(player, living.location())) {
            harmful.forEach((EffectInstance effect) -> living.addEffect(EffectInstance.of(effect.type(), left,
                effect.amplifier())));
          }
        })
        .onLeave((Field dome, EntityRef entity) -> {
          if (entity instanceof LivingRef living) {
            List<EffectInstance> given = entity.uuid().equals(player.uuid()) ? helpful : harmful;
            given.forEach((EffectInstance effect) -> living.removeEffect(effect.type()));
          }
        })
        .build();
    Optional<Field> opened = FieldPort.current().open(field.center(), spec);
    opened.ifPresent((Field dome) -> field.onEnd(dome::close));
    return opened.isPresent();
  }

  private void steep(StasisKit.Field field, PlayerRef player, List<EffectInstance> harmful,
                     List<EffectInstance> helpful) {
    if (field.ended() || !player.isOnline()) {
      return;
    }
    if (!harmful.isEmpty()) {
      for (LivingRef living : StasisKit.pinned(this, field, StasisKit.MAX_PINNED)) {
        if (canPVE(player, living.location())) {
          harmful.forEach(living::addEffect);
        }
      }
    }
    if (!helpful.isEmpty() && field.contains(player.location())) {
      helpful.forEach(player::addEffect);
    }
  }

  private static List<EffectInstance> effects(ItemRef potion) {
    if (!POTIONS.contains(potion.type())) {
      return List.of();
    }
    Optional<PotionContents> contents = potion.potionContents();
    if (contents.isEmpty()) {
      return List.of();
    }
    List<EffectInstance> effects = new ArrayList<>(contents.get().customEffects());
    if (contents.get().potion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(contents.get().potion()));
    }
    effects.removeIf((EffectInstance effect) -> effect.durationTicks() <= 1 && !effect.isInfinite());
    return effects;
  }

  @ConfigDescription("A brewed potion in your off hand is steeped into the field your shard opens.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the potion's level the field gives at levels 1, 2 and 3; never below level I.", impact = "Higher values keep strong potions at full strength.")
    double[] strengthByLevel = {0.5D, 0.75D, 1D};
  }
}
