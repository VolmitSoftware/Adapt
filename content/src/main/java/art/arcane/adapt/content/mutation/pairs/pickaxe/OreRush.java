package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Agility, second ability: each ore Veinminer breaks banks steps of Wind Up speed, spent as a burst
 * when you start sprinting within a few seconds.
 */
public final class OreRush extends PairAbility<OreRush.Config> {
  private static final Id WIND_UP = Id.adapt("agility/wind_up");
  private static final String SLOT = "ore-rush";
  private final Map<UUID, Banked> banked = new ConcurrentHashMap<>();
  private volatile Subscription rushes;

  public OreRush(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    requires(WIND_UP);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stepsPerOreByLevel, level), 1);
    statLore(v, byLevel(getConfig().maxStepsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !PickaxeSignals.veinBreak(e) || !PickaxeVein.isOre(e.block().type())
        || PickaxeSignals.active(WIND_UP, player) == null) {
      return;
    }
    long now = System.currentTimeMillis();
    int cap = byLevel(getConfig().maxStepsByLevel, level);
    int add = byLevel(getConfig().stepsPerOreByLevel, level);
    Banked bank = banked.compute(player.uuid(), (UUID id, Banked old) -> new Banked(
        Math.min(cap, (old == null || old.expiresAt() < now ? 0 : old.steps()) + add), now + getConfig().holdMillis));
    predict(player, level, bank);
  }

  private void predict(PlayerRef player, int level, Banked bank) {
    MotionPort motion = MotionLedger.port();
    if (!motion.available()) {
      return;
    }
    if (rushes == null) {
      rushes = motion.onAct(PickaxesDeclarations.KERNEL_ORE_RUSH, (PlayerRef rusher, MotionResult result) ->
          AdaptApi.scheduler().runEntity(rusher, () -> {
            motion.revoke(rusher, PickaxesDeclarations.KERNEL_ORE_RUSH);
            fire(rusher, null, rusher.location(), false);
          }));
    }
    motion.grant(player, PickaxesDeclarations.KERNEL_ORE_RUSH, new MotionTuning(level, Map.of(
        "speed", getConfig().burstBase + bank.steps() * getConfig().burstPerStep, "lift", 0.05D, "cooldown", 20D)));
    long expires = bank.expiresAt();
    AdaptApi.scheduler().runEntity(player, () -> {
      Banked now = banked.get(player.uuid());
      if (now == null || now.expiresAt() == expires) {
        motion.revoke(player, PickaxesDeclarations.KERNEL_ORE_RUSH);
      }
    }, Math.max(1L, getConfig().holdMillis / 50L) + 1L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSprintEvent e) {
    PlayerRef player = e.player();
    if (!e.isSprinting() || !banked.containsKey(player.uuid()) || MotionLedger.port().available()) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    banked.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Banked steps = banked.remove(player.uuid());
    if (steps == null || steps.expiresAt() < System.currentTimeMillis() || steps.steps() <= 0
        || !player.hasAttribute(Attributes.MOVEMENT_SPEED)) {
      return Outcome.MISSED;
    }
    int ticks = steps.steps() * Math.max(1, getConfig().ticksPerStep);
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED,
        steps.steps() * getConfig().speedPerStep, AttributeOperation.ADD_MULTIPLIED_BASE, ticks);
    cue(player.location(), new FxCue(PickaxesDeclarations.CUE_RUSH_KICK, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.CLOUD, 6, 0, 0.1D, 0, 0.3D, 0.05D));
    return Outcome.lasting(player, ticks);
  }

  record Banked(int steps, long expiresAt) {
  }

  @ConfigDescription("Ores Veinminer breaks bank Wind Up steps, spent as speed when you start sprinting.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wind Up steps banked per ore at levels 1, 2 and 3.", impact = "Higher values charge the rush faster.")
    int[] stepsPerOreByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most steps banked at levels 1, 2 and 3.", impact = "Higher values allow a faster, longer rush.")
    int[] maxStepsByLevel = {8, 12, 16};
    @ConfigDoc(value = "Milliseconds banked steps wait for you to sprint.", impact = "Higher values give more time to start running.")
    long holdMillis = 5_000L;
    @ConfigDoc(value = "Movement speed share each step adds.", impact = "Higher values run faster per step.")
    double speedPerStep = 0.025D;
    @ConfigDoc(value = "Ticks of speed each step lasts.", impact = "Higher values keep the rush going longer.")
    int ticksPerStep = 10;
    @ConfigDoc(value = "Burst speed of the sprint start where it is predicted.", impact = "Higher values launch the rush harder.")
    double burstBase = 0.4D;
    @ConfigDoc(value = "Burst speed each banked step adds where the sprint start is predicted.", impact = "Higher values reward longer veins.")
    double burstPerStep = 0.04D;
  }
}
