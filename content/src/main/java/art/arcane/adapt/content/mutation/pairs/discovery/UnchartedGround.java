package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityVault;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFindEvent;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Discovery leading Agility, second ability: setting foot in a chunk you have never entered resets every Agility
 * air move and gives you speed, so new land keeps you moving.
 */
public final class UnchartedGround extends PairAbility<UnchartedGround.Config> {
  static final Id CUE_UNCHARTED = Id.adapt("discovery/uncharted_ground");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id WIND_BURST = Id.minecraft("entity.breeze.wind_burst");

  public UnchartedGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("map"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(speedTicks(level) / 20D, 0) + "s", 1);
    statLore(v, String.valueOf(speedAmplifier(level) + 1), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(DiscoveryFindEvent e) {
    PlayerRef player = e.player();
    if (!e.chunk() || player.vehicle() != null || player.isGliding() || player.isFlying() || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.at(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    resetAirMoves(player);
    player.addEffect(EffectInstance.of(SPEED, speedTicks(use.level()), speedAmplifier(use.level())));
    Loc feet = player.location();
    cue(feet, new FxCue(CUE_UNCHARTED, FxArgs.builder().integer("level", use.level()).build()), FxPriority.TRAIL,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .ring(Particles.CLOUD, getConfig().ringRadius, 12, 0.1D)
            .ring(Particles.dust(SkillMaterial.DISCOVERY_BRASS, 0.6F), getConfig().ringRadius * 0.6D, 8, 0.2D)
            .sound(WIND_BURST, 0.3F, 1.1F));
    return Outcome.QUIET;
  }

  /**
   * Resets every Agility air move a mutated line has. Skyrunner stands in for Air Dash, Wall Jump and Super Jump
   * there, so its mid-air charges and wall refreshes are the air moves; Vault stays an original and has its cooldown.
   */
  static void resetAirMoves(PlayerRef player) {
    AgilityVault vault = PairAbility.owned(AgilityVault.ID, AgilityVault.class);
    if (vault != null) {
      vault.clearCooldown(player.uuid());
    }
    Skyrunner sky = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    if (sky != null) {
      sky.wallRefreshes.remove(player.uuid());
      sky.refreshCharge(player);
    }
  }

  int speedTicks(int level) {
    return Math.max(1, byLevel(getConfig().speedTicksByLevel, level));
  }

  int speedAmplifier(int level) {
    return Math.max(0, byLevel(getConfig().speedAmplifierByLevel, level));
  }

  @ConfigDescription("Setting foot in a chunk you have never entered resets your Agility moves and gives you speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the speed lasts at levels 1, 2 and 3, in ticks.", impact = "Higher values carry the speed farther between new chunks.")
    int[] speedTicksByLevel = {60, 100, 160};
    @ConfigDoc(value = "Speed amplifier at levels 1, 2 and 3; 0 is Speed I.", impact = "Higher values run faster.")
    int[] speedAmplifierByLevel = {0, 0, 1};
    @ConfigDoc(value = "Radius of the ring at your feet when it fires, in blocks.", impact = "Higher values draw a wider ring.")
    double ringRadius = 0.8D;
  }
}
