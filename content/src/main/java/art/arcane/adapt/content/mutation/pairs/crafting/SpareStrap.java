package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CarriedSupply;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.event.player.ShieldDisableEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/**
 * Crafting leading Blocking, first ability: when an axe knocks your off-hand shield down, or it breaks, a spare shield
 * from your inventory or a carried backpack straps on in its place. The knocked shield keeps its own lockout.
 */
public final class SpareStrap extends PairAbility<SpareStrap.Config> {
  /** Epoch millis until which a knocked shield refuses to block; written on the shield itself so it follows the item. */
  static final DataKey<Long> LOCKED_UNTIL = DataKey.adapt("spare_strap_locked_until", DataCodecs.LONG);
  private static final Id EQUIP = Id.minecraft("item.armor.equip_generic");
  private static final Id LEATHER = Id.minecraft("leather");
  private static final long MILLIS_PER_TICK = 50L;

  public SpareStrap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(cooldownMillis(level), 0), 1);
    statLore(v, onOff(level >= getConfig().raisedFromLevel), 2);
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(ShieldDisableEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !BlockingShields.isShield(player.inventory().offHand()) || spare(player) == null) {
      return;
    }
    fire(player, null, player.location(), false, new Knocked(e, player.isBlocking()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemBreakEvent e) {
    PlayerRef player = e.player();
    if (!BlockingShields.isShield(e.item()) || getActiveLevel(player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      ItemRef off = player.inventory().offHand();
      if (player.isOnline() && !player.isDead() && (off == null || off.isEmpty()) && spare(player) != null) {
        fire(player, null, player.location(), false, new Broken());
      }
    }, 1L);
  }

  /** A shield still inside its knocked time refuses to come up. */
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    if (!e.action().isRightClick()) {
      return;
    }
    ItemRef held = e.item();
    if (held == null || !BlockingShields.isShield(held)) {
      return;
    }
    long left = lockedFor(held);
    if (left > 0L) {
      e.setUseItem(UseResult.DENY);
    } else if (held.data().get(LOCKED_UNTIL) != null) {
      ItemRef cleared = held.copy();
      cleared.data().remove(LOCKED_UNTIL);
      if (e.hand() == Hand.OFF_HAND) {
        e.player().inventory().setOffHand(cleared);
      } else {
        e.player().inventory().setMainHand(cleared);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Knocked knocked = context(Knocked.class);
    if (knocked == null && context(Broken.class) == null) {
      return Outcome.MISSED;
    }
    ItemRef spare = spare(player);
    if (spare == null || CarriedSupply.take(player, (ItemRef item) -> item.isSimilar(spare), 1) != 1) {
      return Outcome.MISSED;
    }
    ItemRef strapped = spare.copyWithAmount(1);
    PlayerInventoryRef inventory = player.inventory();
    if (knocked != null) {
      ItemRef down = inventory.offHand().copy();
      down.data().set(LOCKED_UNTIL, AdaptApi.clock().millis() + knocked.event().ticks() * MILLIS_PER_TICK);
      inventory.setOffHand(strapped);
      stow(player, down);
      boolean raised = knocked.blocking() && use.level() >= getConfig().raisedFromLevel;
      if (raised) {
        knocked.event().setCancelled(true);
      } else {
        knocked.event().setTicks(0);
        player.stopUsingItem();
      }
      AdaptApi.scheduler().runEntity(player, () -> settle(player, down), getConfig().settleTicks);
    } else {
      inventory.setOffHand(strapped);
    }
    player.setCooldown(strapped.type(), 0);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    strapCue(player, strapped);
    return Outcome.QUIET;
  }

  /**
   * After the disable settles, a cooldown another hook set on the shield type (Shield Splitter does so a tick later) is
   * moved onto the knocked shield's own lockout, so the strapped spare stays usable.
   */
  private void settle(PlayerRef player, ItemRef down) {
    ItemRef off = player.inventory().offHand();
    if (!player.isOnline() || off == null || !BlockingShields.isShield(off) || lockedFor(off) > 0L) {
      return;
    }
    int ticks = Math.max(player.cooldownTicks(off.type()), player.cooldownTicks(BlockingShields.SHIELD));
    if (ticks <= 0) {
      return;
    }
    player.setCooldown(off.type(), 0);
    player.setCooldown(BlockingShields.SHIELD, 0);
    long until = AdaptApi.clock().millis() + ticks * MILLIS_PER_TICK;
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      Long locked = item == null ? null : item.data().get(LOCKED_UNTIL);
      if (locked != null && item.isSimilar(down) && locked < until) {
        ItemRef longer = item.copy();
        longer.data().set(LOCKED_UNTIL, until);
        inventory.setItem(slot, longer);
        return;
      }
    }
  }

  /** The first shield carried that is free to strap on, inventory first; null when none is. */
  private static @Nullable ItemRef spare(PlayerRef player) {
    return CarriedSupply.find(player, (ItemRef item) -> BlockingShields.isShield(item) && lockedFor(item) <= 0L);
  }

  /** Millis a knocked shield still refuses to block; 0 when free. */
  static long lockedFor(ItemRef shield) {
    Long until = shield.data().get(LOCKED_UNTIL);
    return until == null ? 0L : Math.max(0L, until - AdaptApi.clock().millis());
  }

  private static void stow(PlayerRef player, ItemRef item) {
    for (ItemRef left : player.inventory().addItem(item)) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  private void strapCue(PlayerRef player, ItemRef strapped) {
    Loc hand = FxAnchors.shield(player, Hand.OFF_HAND);
    FxArgs args = FxArgs.builder().vector("direction", GuardFx.level(player)).id("item", strapped.type()).build();
    cue(hand, new FxCue(CraftingPairCues.SPARE_STRAP, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.itemCrack(AdaptApi.platform().host().items().create(LEATHER, 1)), 6, 0D, 0D, 0D,
                getConfig().flickSpread, getConfig().flickSpeed)
            .chord(EQUIP, 0.8F, 1.0F, Sounds.ITEM_SHIELD_BLOCK, 0.6F, (float) getConfig().blockPitch));
    GuardFx.packCard(this, hand, player, PackLook.EDGE_RING, SkillMaterial.BLOCKING_SLATE, getConfig().packRingSize,
        GuardFx.facing(GuardFx.level(player)), getConfig().packRingTicks, (PlayerRef viewer) -> true);
  }

  /** The disable that knocked the shield down, and whether the shield was raised when it landed. */
  private record Knocked(ShieldDisableEvent event, boolean blocking) {
  }

  /** The off-hand shield broke. */
  private record Broken() {
  }

  @ConfigDescription("When an axe knocks your off-hand shield down or it breaks, a spare shield you carry straps on in its place.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Level from which a spare straps on already raised when you were holding block.", impact = "Lower values keep the guard up at lower levels.")
    int raisedFromLevel = 3;
    @ConfigDoc(value = "Ticks after a disable before a cooldown another hook put on the shield type moves onto the knocked shield.", impact = "Raise it if a late disable still locks the spare.")
    int settleTicks = 2;
    @ConfigDoc(value = "Pitch of the shield clack when the spare locks in.", impact = "Higher values sound lighter.")
    double blockPitch = 1.6D;
    @ConfigDoc(value = "Spread of the leather flecks at the off hand.", impact = "Higher values scatter the flecks wider.")
    double flickSpread = 0.12D;
    @ConfigDoc(value = "Speed of the leather flecks at the off hand.", impact = "Higher values flick the flecks further.")
    double flickSpeed = 0.06D;
    @ConfigDoc(value = "Size in blocks of the strap ring resource pack viewers see.", impact = "Higher values draw a larger ring.")
    double packRingSize = 0.5D;
    @ConfigDoc(value = "Ticks the strap ring resource pack viewers see is held.", impact = "Higher values keep the ring longer.")
    int packRingTicks = 5;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 14_000L, 8_000L};
    }
  }
}
