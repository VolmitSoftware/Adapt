package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Seaborne leading Golemancy, second ability: staying by your iron golem underwater refills your air. */
public final class DivingBell extends PairAbility<DivingBell.Config> {
  private static final Rgb TIDE_HAZE = Rgb.of(0x2A6F8F);
  private static final Id IRON_GOLEM = Id.minecraft("iron_golem");
  private static final int TICKS_PER_BUBBLE = 30;
  private static final int BELL_TICKS = 40;
  private final Map<UUID, Field> bells = new ConcurrentHashMap<>();

  public DivingBell(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("conduit"));
    setInterval(1000L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bubblesByLevel, level), 1);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> breathe(player));
      }
    }
  }

  void breathe(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isInWater() || player.remainingAir() >= player.maximumAir()) {
      return;
    }
    for (LivingRef nearby : SeaborneKit.around(player, player.location(), getConfig().reach)) {
      if (IRON_GOLEM.equals(nearby.type())
          && GolemancyRuntime.handle(nearby).map(GolemHandle::owner).filter(player.uuid()::equals).isPresent()) {
        player.setRemainingAir(Math.min(player.maximumAir(),
            player.remainingAir() + byLevel(getConfig().bubblesByLevel, level) * TICKS_PER_BUBBLE));
        if (bell(player, nearby)) {
          return;
        }
        fx(player.eyeLocation(), FxPriority.AMBIENT, FxKind.AESTHETIC, player).column(Particles.BUBBLE, 3, 0.5D);
        return;
      }
    }
  }

  /**
   * The golem's air dome, where fields exist: a clear bubble that follows it, inside which the owner sees no water fog.
   * Kept open while the owner keeps breathing from it.
   */
  private boolean bell(PlayerRef player, LivingRef golem) {
    if (!FieldPort.current().available()) {
      return false;
    }
    Field open = bells.get(golem.uuid());
    if (open != null && open.active()) {
      return true;
    }
    FieldSpec spec = FieldSpec.builder(AdaptIds.EntityStyles.TIDE_DOME, getConfig().reach)
        .shape(FieldSpec.Shape.SPHERE, getConfig().reach)
        .lifetimeTicks(BELL_TICKS)
        .owner(player)
        .onEnter((Field field, EntityRef entered) -> {
          if (entered instanceof PlayerRef owner && owner.uuid().equals(player.uuid()) && ScreenPort.current().renders(owner)) {
            ScreenPort.current().play(owner, ScreenFx.held(AdaptIds.ScreenEffects.SCREEN_HAZE, 0.35F).color(TIDE_HAZE));
          }
        })
        .onLeave((Field field, EntityRef left) -> {
          if (left instanceof PlayerRef owner) {
            ScreenPort.current().stop(owner, AdaptIds.ScreenEffects.SCREEN_HAZE);
          }
        })
        .build();
    Optional<Field> bell = FieldPort.current().attach(golem, spec);
    bell.ifPresent((Field field) -> bells.put(golem.uuid(), field));
    return bell.isPresent();
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("Standing near your iron golem underwater refills your air, as if Organic Oxygen Tank drew it from the golem.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Air bubbles refilled each second at levels 1, 2 and 3; a full bar holds 10.", impact = "Higher values keep you under longer.")
    int[] bubblesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Distance to your golem in blocks.", impact = "Higher values let you stray farther from it.")
    double reach = 3D;
  }
}
