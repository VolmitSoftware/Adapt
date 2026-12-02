package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstoneRecovery;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismCompostCascade;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.HerbalismDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Herbalism leading Enchanting, second ability: a Compost Cascade takes the enchanted gear in your off hand and pays its
 * enchantments back as experience, as Grindstone Recovery's bonus pays.
 */
public final class LoreCompost extends PairAbility<LoreCompost.Config> {
  private Subscription cascadeHook = Subscription.NONE;

  private static final Id COMPOSTER = Id.minecraft("composter");

  public LoreCompost(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    cascadeHook = HerbalismCompostCascade.PRESSES.before(this, (PlayerRef player) -> {
      BlockRef composter = HerbalismCompostCascade.aimedComposter(player);
      if (composter != null) {
        compost(player, composter);
      }
    });
  }

  @Override
  public void unregister() {
    cascadeHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef composter = e.clickedBlock();
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && e.hand() == Hand.MAIN_HAND && e.useBlock() != UseResult.DENY
        && composter != null && player.isSneaking()
        && BindingRoute.vanilla(player, HerbalismDeclarations.COMPOST_CASCADE)) {
      compost(player, composter);
    }
  }

  private void compost(PlayerRef player, BlockRef composter) {
    if (!COMPOSTER.equals(composter.type()) || getActiveLevel(player) <= 0 || player.hasCooldown(COMPOSTER)
        || enchantLevels(player.inventory().offHand()) <= 0 || HerbalismParts.level(HerbalismCompostCascade.ID, player) <= 0) {
      return;
    }
    fire(player, null, composter.center(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    EnchantingGrindstoneRecovery recovery = PairAbility.owned(EnchantingGrindstoneRecovery.ID, EnchantingGrindstoneRecovery.class);
    int recoveryLevel = HerbalismParts.level(EnchantingGrindstoneRecovery.ID, player);
    ItemRef gear = player.inventory().offHand();
    int levels = enchantLevels(gear);
    if (recovery == null || recoveryLevel <= 0 || levels <= 0) {
      return Outcome.MISSED;
    }
    int xp = (int) Math.round(levels * recovery.getBonusXp(recoveryLevel) * byLevel(getConfig().shareByLevel, use.level()));
    if (xp <= 0) {
      return Outcome.MISSED;
    }
    player.inventory().setOffHand(AdaptApi.platform().host().items().empty());
    player.giveExp(xp);
    cue(use.center(), new FxCue(Id.adapt("herbalism/compost_fill"), FxArgs.builder().id("accent", Id.adapt("glyph")).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .particle(Particles.ENCHANT, 16, 0, 0.6D, 0, 0.5D, 0.1D)
            .sound(Sounds.BLOCK_GRINDSTONE_USE, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  private static int enchantLevels(ItemRef item) {
    if (item == null || item.isEmpty()) {
      return 0;
    }
    int levels = 0;
    for (int level : item.enchantments().values()) {
      levels += Math.max(0, level);
    }
    for (int level : item.storedEnchantments().values()) {
      levels += Math.max(0, level);
    }
    return levels;
  }

  @ConfigDescription("Compost Cascade takes the enchanted gear in your off hand and pays its enchantments back as experience.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of Grindstone Recovery's bonus paid per enchantment level at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values pay more experience per piece.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
  }
}
