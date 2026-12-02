package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.skill.SwordsDeclarations;

/**
 * Crafting leading Swords, second ability: sneak right-click with a sword in hand and a grindstone in the other to run
 * Whetstone Ritual without a placed grindstone, at part of its bonus.
 */
public final class PocketWhetstone extends PairAbility<PocketWhetstone.Config> {
  private static final Id GRINDSTONE = Id.minecraft("grindstone");
  private Subscription honeKey = Subscription.NONE;

  public PocketWhetstone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    honeKey = BindingRoute.on(this, CraftingDeclarations.BIND_POCKET_WHETSTONE, (PlayerRef p) -> hone(p, false));
  }

  @Override
  public void unregister() {
    honeKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.hand() != Hand.MAIN_HAND || !e.action().isRightClick()
        || !BindingRoute.vanilla(e.player(), CraftingDeclarations.BIND_POCKET_WHETSTONE)) {
      return;
    }
    if (hone(e.player(), true)) {
      e.setCancelled(true);
    }
  }

  private boolean hone(PlayerRef player, boolean gesture) {
    if ((gesture && !player.isSneaking()) || !player.inventory().mainHand().type().path().endsWith("_sword")
        || !GRINDSTONE.equals(player.inventory().offHand().type()) || getActiveLevel(player) <= 0) {
      return false;
    }
    return fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    SwordsWhetstoneRitual ritual = PairAbility.owned(SwordsWhetstoneRitual.ID, SwordsWhetstoneRitual.class);
    int level = ritual == null ? 0 : Parents.level(player, SwordsWhetstoneRitual.ID);
    if (level <= 0) {
      return Outcome.MISSED;
    }
    int ticks = ritual.getBuffDurationTicks(level);
    double damage = SwordsWhetstoneRitual.sharpnessDamage(ritual.getBuffStrength(level))
        * byLevel(getConfig().shareByLevel, use.level());
    AdaptAttributeService.get().applyTimed(player, ritual.getId().toString(), "sharp", Attributes.ATTACK_DAMAGE, damage,
        AttributeOperation.ADD_VALUE, ticks);
    FidelityKit.layer(player, SwordsDeclarations.LAYER_GRINDSTONE, null, 0, 20);
    SwordsWhetstoneRitual.glint(player, ticks, 0);
    cue(player.location().add(0, 1, 0), new FxCue(CraftingPairCues.POCKET_WHETSTONE, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 8, 0, 0.3D, 0, 0.3D, 0.05D)
            .sound(Sounds.BLOCK_GRINDSTONE_USE, 0.8F, 1.3F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A grindstone held in the other hand runs Whetstone Ritual on your sword at part of its bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the ritual's sharpness a held grindstone gives at levels 1, 2 and 3.", impact = "Higher values sharpen closer to a placed grindstone.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 60_000L, 60_000L};
    }
  }
}
