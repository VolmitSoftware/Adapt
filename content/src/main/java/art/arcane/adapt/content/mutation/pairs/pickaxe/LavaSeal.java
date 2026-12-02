package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Pickaxes leading Nether, third ability: when a block you mine opens onto lava next to you, Fire Resistance holds
 * off the burn completely for a few seconds and Lava Walker speeds you out of the flow.
 */
public final class LavaSeal extends PairAbility<LavaSeal.Config> {
  private static final Id SURFACE = Id.adapt("pickaxe/lava_seal");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final String SLOT = "lava-seal";

  public LavaSeal(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lava_bucket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().immunityTicksByLevel, level) * 50L, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || !QuenchStrike.touchesLava(e.block())) {
      return;
    }
    Loc feet = player.location();
    if (e.block().center().distanceSquared(feet.add(0, 1D, 0)) > getConfig().reach * getConfig().reach) {
      return;
    }
    fire(player, null, e.block().center(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = byLevel(getConfig().immunityTicksByLevel, use.level());
    player.addEffect(EffectInstance.of(FIRE_RESISTANCE, ticks, 0));
    player.setFireTicks(0);
    if (SurfacePort.current().available()
        && SurfacePort.current().grant(player, new SurfaceSpec(SURFACE, SurfaceSpec.Medium.LAVA, 1.5D, ticks)).isPresent()) {
      cue(player.location(), new FxCue(PickaxesDeclarations.CUE_LAVA_SEAL, FxArgs.builder().number("radius", 1.2D).build()),
          FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> {
        TradeLooks.heaveRig(this, player.location(), 0.4D, 1.3D, 0.15D, Id.minecraft("basalt"), 12, FxKind.FUNCTIONAL,
            player);
        fallback.sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.6F, 0.8F);
      });
      return Outcome.lasting(player, ticks);
    }
    if (player.hasAttribute(Attributes.MOVEMENT_SPEED)) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED,
          getConfig().escapeSpeed, AttributeOperation.ADD_MULTIPLIED_BASE, ticks);
    }
    fx(player.location().add(0, 1, 0), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player)
        .particle(Particles.LAVA, 4, 0, 0.3D, 0, 0.3D, 0D)
        .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.6F, 0.8F);
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Mining into lava next to you gives a few seconds of full fire immunity and a burst of speed out.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of fire immunity at levels 1, 2 and 3.", impact = "Higher values give more time to get clear.")
    int[] immunityTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Blocks from your body the opened lava must be to count.", impact = "Higher values guard against farther breaches.")
    double reach = 3D;
    @ConfigDoc(value = "Movement speed share added while you escape.", impact = "Higher values carry you out faster.")
    double escapeSpeed = 0.3D;

    public Config() {
      cooldownMillisByLevel = new long[]{45_000L, 35_000L, 25_000L};
    }
  }
}
