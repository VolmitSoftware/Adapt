package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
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
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.fx.ParticleData;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** Herbalism leading Pickaxe, third ability: glow berries eaten below sea level give Haste for a while. */
public final class MinersLunch extends PairAbility<MinersLunch.Config> {
  private static final Id GLOW_BERRIES = Id.minecraft("glow_berries");
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id FALLING_DUST = Id.minecraft("falling_dust");
  private static final Id STONE = Id.minecraft("stone");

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
    fire(player, null, player.location(), false, e.hand());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) (byLevel(getConfig().millisByLevel, use.level()) / 50L);
    player.addEffect(EffectInstance.of(HASTE, ticks, byLevel(getConfig().amplifierByLevel, use.level())));
    Hand eaten = context(Hand.class);
    boolean off = eaten == Hand.OFF_HAND;
    ItemRef main = player.inventory().mainHand();
    Id pick = ItemKinds.isPickaxe(main) ? main.type() : null;
    lunchFx(player, off, pick);
    return Outcome.lasting(player, ticks);
  }

  /** The berry glows in the hand that ate it; a held pickaxe sheds a little stone. */
  private void lunchFx(PlayerRef player, boolean off, @Nullable Id pick) {
    FxArgs.Builder args = FxArgs.builder().flag("off", off);
    if (pick != null) {
      args.id("pick", pick);
    }
    Vec3 berry = FxAnchors.handOffset(player, off ? Hand.OFF_HAND : Hand.MAIN_HAND);
    Vec3 tool = FxAnchors.handOffset(player, Hand.MAIN_HAND).add(0D, 0.2D, 0D);
    HerbalismFidelity.cue(this, (EntityRef) player, "miners_lunch", args.build(), FxPriority.AMBIENT, FxKind.AESTHETIC,
        player, (FxEmitter emitter) -> {
          emitter.particle(Particles.GLOW, 3, berry.x(), berry.y(), berry.z(), 0.08D, 0.01D);
          if (pick != null) {
            emitter.particle(new ParticleSpec(FALLING_DUST, new ParticleData.Block(AdaptApi.platform().host().items()
                    .blockState(STONE))), 3, tool.x(), tool.y(), tool.z(), 0.1D, 0D)
                .sound(Sounds.BLOCK_STONE_HIT, 0.35F, 1.3F);
          }
        });
  }

  @ConfigDescription("Glow berries eaten below sea level give you Haste for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Haste amplifier at levels 1, 2 and 3, 0 for Haste I.", impact = "Higher values mine faster.")
    int[] amplifierByLevel = {0, 1, 1};
    @ConfigDoc(value = "How long the Haste lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep you mining fast longer.")
    long[] millisByLevel = {45_000L, 90_000L, 180_000L};
  }
}
