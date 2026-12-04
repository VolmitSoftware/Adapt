package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Herbalism leading Pickaxe, third ability: glow berries eaten below sea level give Haste for a while. */
public final class MinersLunch extends PairAbility<MinersLunch.Config> {
  private static final Id GLOW_BERRIES = Id.minecraft("glow_berries");
  private static final Id HASTE = Id.minecraft("haste");

  public MinersLunch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("baked_potato"));
    requires(HerbalismHungryHippo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + (byLevel(getConfig().amplifierByLevel, level) + 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().millisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (!GLOW_BERRIES.equals(e.item().type()) || getActiveLevel(player) <= 0
        || player.location().y() >= player.world().seaLevel()
        || HerbalismParts.level(HerbalismHungryHippo.ID, player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) (byLevel(getConfig().millisByLevel, use.level()) / 50L);
    player.addEffect(EffectInstance.of(HASTE, ticks, byLevel(getConfig().amplifierByLevel, use.level())));
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction();
    Loc hand = eye.add(look.x() * 0.45D, -0.35D, look.z() * 0.45D);
    HerbalismLuck.luckySparkle(this, player, hand.add(-0.5D, -0.5D, -0.5D), Id.minecraft("glow"),
        new Rgb(120, 220, 230), Sounds.BLOCK_AMETHYST_BLOCK_CHIME, (FxEmitter emitter) -> emitter
            .particle(Particles.GLOW, 8, 0, 0.4D, 0, 0.4D, 0.02D));
    return Outcome.lasting(player, ticks);
  }

  @ConfigDescription("Glow berries eaten below sea level give you Haste for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Haste amplifier at levels 1, 2 and 3, 0 for Haste I.", impact = "Higher values mine faster.")
    int[] amplifierByLevel = {0, 0, 1};
    @ConfigDoc(value = "How long the Haste lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you mining fast longer.")
    long[] millisByLevel = {15_000L, 20_000L, 30_000L};
  }
}
