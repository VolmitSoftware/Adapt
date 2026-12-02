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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pickaxes leading Axes, first ability: Ore Chisel works on logs, chipping off a plank and a stick while the log
 * stays, until the log's chips are spent. With Bark Hide, chips harden you with a little absorption.
 */
public final class BarkChisel extends PairAbility<BarkChisel.Config> {
  private static final Id STICK = Id.minecraft("stick");
  private static final Id BARK_HIDE = Id.adapt("axe/bark_hide");
  private static final String SLOT = "bark-chisel";
  private static final int MAX_TRACKED_LOGS = 512;
  private final Map<Long, Integer> chipped = new LinkedHashMap<>(64, 0.75F, true);

  private Subscription key = Subscription.NONE;

  public BarkChisel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().chipsByLevel, level), 1);
    statLore(v, byLevel(getConfig().chipsPerStackByLevel, level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    key = BindingRoute.on(this, PickaxesDeclarations.Bindings.CHISEL, (PlayerRef player) -> pressed(player, player.targetBlock(5)));
  }

  @Override
  public void unregister() {
    key.cancel();
    key = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (!BindingRoute.vanilla(e.player(), PickaxesDeclarations.Bindings.CHISEL) || e.action() != InteractAction.RIGHT_CLICK_BLOCK
        || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return;
    }
    pressed(e.player(), e.clickedBlock());
  }

  private void pressed(PlayerRef player, @Nullable BlockRef log) {
    if (!player.isOnline() || log == null || !ItemKinds.isLog(log.type()) || !PickaxeSignals.chiselKey(player)
        || player.hasCooldown(player.inventory().mainHand().type()) || getActiveLevel(player) <= 0
        || !canBlockBreak(player, log.location())) {
      return;
    }
    fire(player, null, log.center(), Mutations.farmed(log), log);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef log = context(BlockRef.class);
    ItemRef planks = log == null ? null : planks(log.type());
    if (planks == null || planks.isEmpty()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long key = key(log);
    int used;
    synchronized (chipped) {
      used = chipped.getOrDefault(key, 0);
      if (used >= byLevel(getConfig().chipsByLevel, use.level())) {
        return Outcome.MISSED;
      }
      chipped.put(key, used + 1);
      if (chipped.size() > MAX_TRACKED_LOGS) {
        chipped.remove(chipped.keySet().iterator().next());
      }
    }
    ItemRef hand = player.inventory().mainHand();
    player.setCooldown(hand.type(), Math.max(1, getConfig().cooldownTicks));
    HudStatus.cooldown(player, this, Math.max(1, getConfig().cooldownTicks) * 50L);
    log.world().dropItemNaturally(log.center().position(), planks);
    log.world().dropItemNaturally(log.center().position(), AdaptApi.platform().host().items().create(STICK, 1));
    if ((used + 1) % Math.max(1, byLevel(getConfig().chipsPerStackByLevel, use.level())) == 0
        && PickaxeSignals.active(BARK_HIDE, player) != null) {
      harden(player);
    }
    cue(log.center(),
        new FxCue(PickaxesDeclarations.CUE_BARK_CHIPS,
        FxArgs.builder().id("block", log.type()).vector("direction", player.location().direction()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.blockCrack(log.state()), 8, 0, 0, 0, 0.1D, 0.05D)
        .sound(Sounds.ITEM_AXE_STRIP, 0.6F, 1.3F));
    return Outcome.INSTANT;
  }

  private void harden(PlayerRef player) {
    int cap = Math.max(1, getConfig().maxAbsorption);
    if (player.hasAttribute(Attributes.MAX_ABSORPTION)) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MAX_ABSORPTION, cap,
          AttributeOperation.ADD_VALUE, getConfig().hideTicks);
    }
    player.setAbsorption(Math.min(cap, player.absorption() + 1D));
  }

  /** One plank of the log's wood, or null for a block that has no planks. */
  static ItemRef planks(Id log) {
    String path = log.path();
    if (path.startsWith("stripped_")) {
      path = path.substring("stripped_".length());
    }
    String wood = path.endsWith("_log") ? path.substring(0, path.length() - 4)
        : path.endsWith("_wood") ? path.substring(0, path.length() - 5)
        : path.endsWith("_stem") ? path.substring(0, path.length() - 5)
        : path.endsWith("_hyphae") ? path.substring(0, path.length() - 7) : null;
    return wood == null ? null : AdaptApi.platform().host().items().create(log.withPath(wood + "_planks"), 1);
  }

  private static long key(BlockRef block) {
    return (((long) block.x() & 0x3FFFFFFL) << 38) | (((long) block.z() & 0x3FFFFFFL) << 12) | ((long) block.y() & 0xFFFL);
  }

  @ConfigDescription("Ore Chisel chips planks and sticks off logs, and with Bark Hide the chips harden you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chips one log gives at levels 1, 2 and 3.", impact = "Higher values get more wood from each log.")
    int[] chipsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Chips per point of Bark Hide absorption at levels 1, 2 and 3.", impact = "Lower values harden you faster.")
    int[] chipsPerStackByLevel = {2, 1, 1};
    @ConfigDoc(value = "Most absorption the chips give.", impact = "Higher values let chips stack more protection.")
    int maxAbsorption = 4;
    @ConfigDoc(value = "Ticks the extra absorption room lasts.", impact = "Higher values keep the hardening longer.")
    long hideTicks = 600L;
    @ConfigDoc(value = "Ticks of pickaxe cooldown after each chip.", impact = "Higher values slow chipping.")
    int cooldownTicks = 10;
  }
}
