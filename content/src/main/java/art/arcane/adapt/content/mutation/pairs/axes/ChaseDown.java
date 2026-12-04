package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Axes leading Agility, third ability: striking a well Sundered creature puts you at full running speed at once. */
public final class ChaseDown extends PairAbility<ChaseDown.Config> {
  private static final Id SPEED = Id.minecraft("speed");

  public ChaseDown(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
    requires(SunderingCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().holdMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null || AxesKit.sunderStacks(hit.attacker(), hit.target()) < getConfig().stacksNeeded) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) (byLevel(getConfig().holdMillisByLevel, use.level()) / 50L);
    player.addEffect(EffectInstance.of(SPEED, ticks, getConfig().speedAmplifier));
    player.setSprinting(true);
    ScreenPort screen = ScreenPort.current();
    if (screen.renders(player)) {
      screen.play(player, ScreenFx.pulse(AdaptIds.ScreenEffects.SCREEN_RUSH, 0.25F, 6));
    }
    AxesKit.cue(this, player, AxesDeclarations.CUE_DUST_TRAIL, FxArgs.builder().number("ticks", ticks).build(),
        FxPriority.GAMEPLAY, player, () -> GearRigs.shock(this, player.location(), 0.2D, 0.9D, GearRigs.ground(player.location(), GearRigs.DUST), 8,
            FxKind.AESTHETIC, player, GearRigs.FALLBACK));
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Striking a creature that carries 3 Sunder stacks puts you at Wind Up's top running speed for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sunder stacks the target must already carry.", impact = "Lower values set it off sooner in a fight.")
    int stacksNeeded = 3;
    @ConfigDoc(value = "How long the top speed holds at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you fast longer.")
    long[] holdMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Speed effect amplifier that stands for Wind Up's top stage; 1 is Speed II.", impact = "Higher values run faster.")
    int speedAmplifier = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 9_000L};
    }
  }
}
