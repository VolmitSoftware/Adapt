package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.skill.KineticsDeclarations;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeStoneSkin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Kinetics leading Pickaxe, second ability: bracing in Heavy Frame holds your Stone Skin Resistance on you. */
public final class StoneFrame extends PairAbility<StoneFrame.Config> {
  private static final Id CUE_SKIN = Id.adapt("kinetics/stone_frame");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final int PERIOD_TICKS = 20;
  private static final int REFRESH_TICKS = 40;
  private final Map<UUID, TaskHandle> holds = playerState();
  private Subscription braceKey = Subscription.NONE;

  public StoneFrame(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("polished_andesite"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50D, 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    braceKey.cancel();
    braceKey = BindingRoute.on(this, KineticsDeclarations.HEAVY_FRAME, (PlayerRef p) -> braced(p));
  }

  @Override
  public void unregister() {
    braceKey.cancel();
    braceKey = Subscription.NONE;
    holds.values().forEach(TaskHandle::cancel);
    holds.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking() && BindingRoute.vanilla(e.player(), KineticsDeclarations.HEAVY_FRAME)) {
      braced(e.player());
    }
  }

  /** Called as Heavy Frame's brace starts; holds Stone Skin once the stance is on. */
  private void braced(PlayerRef p) {
    if (getActiveLevel(p) <= 0 || holds.containsKey(p.uuid())
        || KineticsKit.learned(PickaxeStoneSkin.ID, p) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(p, () -> {
      if (KineticsKit.braced(p) && p.hasEffect(RESISTANCE)) {
        fire(p, null, p.location(), false);
      }
    }, 1L);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    EffectInstance resistance = p.effect(RESISTANCE);
    if (resistance == null || holds.containsKey(p.uuid())) {
      return Outcome.MISSED;
    }
    int amplifier = resistance.amplifier();
    int hold = byLevel(getConfig().holdTicksByLevel, use.level());
    AtomicInteger held = new AtomicInteger();
    TaskHandle task = AdaptApi.scheduler().repeatEntity(p, () -> {
      if (!p.isOnline() || !KineticsKit.braced(p) || held.addAndGet(PERIOD_TICKS) > hold) {
        stop(p);
        return;
      }
      EffectInstance now = p.effect(RESISTANCE);
      if (now == null || now.amplifier() <= amplifier) {
        p.addEffect(EffectInstance.of(RESISTANCE, REFRESH_TICKS, amplifier).withAmbient(true));
      }
    }, 0L, PERIOD_TICKS, () -> holds.remove(p.uuid()));
    holds.put(p.uuid(), task);
    if (LayerPort.current().available()) {
      LayerPort.current().show(p, LayerSpec.of(KineticsMotionIds.LAYER_STONE_SKIN).forTicks(hold));
    }
    cue(p.location(), KineticsKit.cue(CUE_SKIN, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    return Outcome.lasting(p, hold);
  }

  private void stop(PlayerRef p) {
    TaskHandle task = holds.remove(p.uuid());
    LayerPort.current().hide(p, KineticsMotionIds.LAYER_STONE_SKIN);
    if (task != null) {
      task.cancel();
    }
  }

  @ConfigDescription("Bracing in Heavy Frame keeps your Stone Skin Resistance from fading.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Longest the Resistance is held while braced at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the stacks through longer fights.")
    int[] holdTicksByLevel = {200, 400, 600};
  }
}
