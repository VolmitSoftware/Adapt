package art.arcane.adapt.content.mutation.pairs.unarmed;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Unarmed leading Crafting, first ability: sneak and press swap-hands twice on a weapon, tool or armor piece and it is
 * broken down into Temper, held as player data. While any is held, each bare-hand hit on a hostile creature burns one
 * for extra damage that bites through armor.
 */
public final class ScrapTemper extends PairAbility<ScrapTemper.Config> {
  static final Id CUE = UnarmedDeclarations.cue("scrap_temper");
  private static final int TEMPER_BYTES = 8;

  private final MutationStore.PlayerSlot<Integer> store = MutationStore.player(this, "temper", DataCodecs.INT, TEMPER_BYTES);
  /** Player, then the piece the first press armed and when that arming ends. */
  private final Map<UUID, Armed> armed = playerState();
  /** Player, then the material of the piece they broke down last, for the sparks their punches throw. */
  private final Map<UUID, ScrapMaterial> last = playerState();
  private Subscription key = Subscription.NONE;

  public ScrapTemper(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherite_scrap"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().capByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
    statLore(v, Format.pc(byLevel(getConfig().armorCutByLevel, level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    key = BindingRoute.on(this, UnarmedDeclarations.TEMPER, this::press);
  }

  @Override
  public void unregister() {
    key.cancel();
    armed.clear();
    last.clear();
    super.unregister();
  }

  /** Temper the player holds now. */
  public int held(PlayerRef player) {
    Integer held = store.get(player);
    return held == null ? 0 : Math.max(0, held);
  }

  /** Most Temper the player can hold at their level; 0 without the ability. */
  public int cap(PlayerRef player) {
    int level = getActiveLevel(player);
    return level <= 0 ? 0 : byLevel(getConfig().capByLevel, level);
  }

  /** Adds up to {@code amount} Temper without passing the cap; the amount actually added. */
  public int add(PlayerRef player, int amount) {
    int held = held(player);
    int gained = Math.max(0, Math.min(amount, cap(player) - held));
    if (gained > 0 && store.set(player, held + gained)) {
      return gained;
    }
    return 0;
  }

  /** Temper a piece is worth: its material tier plus one per enchantment level; 0 for anything that cannot be broken down. */
  public int value(@Nullable ItemRef piece) {
    ScrapMaterial material = ScrapMaterial.of(piece);
    if (material == null) {
      return 0;
    }
    int levels = 0;
    for (int level : piece.enchantments().values()) {
      levels += Math.max(0, level);
    }
    return byLevel(getConfig().temperByTier, material.tier() + 1) + levels * getConfig().perEnchantLevel;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !player.isSneaking()
        || !BindingRoute.vanilla(player, UnarmedDeclarations.TEMPER) || ScrapMaterial.of(e.offHand()) == null) {
      return;
    }
    e.setCancelled(true);
    press(player);
  }

  private void press(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || !player.isSneaking()) {
      return;
    }
    ItemRef hand = player.inventory().mainHand();
    if (ScrapMaterial.of(hand) == null) {
      armed.remove(player.uuid());
      return;
    }
    long now = AdaptApi.clock().millis();
    Armed pending = armed.get(player.uuid());
    if (pending == null || now > pending.until() || !pending.item().isSimilar(hand)
        || pending.item().amount() != hand.amount()) {
      armed.put(player.uuid(), new Armed(hand.copy(), now + getConfig().confirmMillis));
      say(player, TextFormat.GOLD, Text.key(PairMessages.signatureKey(getSlot()) + ".confirm")
          .with("temper", value(hand) * hand.amount()));
      return;
    }
    armed.remove(player.uuid());
    fire(player, null, player.location(), false, new Breakdown(hand.copy()));
  }

  /** Spends one Temper on a bare-hand hit on a hostile creature, with the damage and the armor bite. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()
        || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player) || held(player) <= 0
        || !spends(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, new Punch(e, target));
  }

  /** Hostile creatures, creatures after the player and players the PvP rules allow; never neutral mobs or pets. */
  private boolean spends(PlayerRef player, LivingRef target) {
    if (target instanceof PlayerRef) {
      return canDamageTarget(player, target);
    }
    boolean hostile = UnarmedKit.hostile(target)
        || (target instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid()));
    return hostile && target.tameOwner() == null && canDamageTarget(player, target);
  }

  @Override
  public Outcome run(BlockUse use) {
    Breakdown breakdown = context(Breakdown.class);
    if (breakdown != null) {
      return breakDown(use.player(), breakdown.item());
    }
    Punch punch = context(Punch.class);
    return punch == null ? Outcome.MISSED : burn(use.player(), use.level(), punch);
  }

  private Outcome breakDown(PlayerRef player, ItemRef before) {
    ItemRef hand = player.inventory().mainHand();
    ScrapMaterial material = ScrapMaterial.of(hand);
    if (material == null || !hand.isSimilar(before) || hand.amount() != before.amount()) {
      return Outcome.MISSED;
    }
    int held = held(player);
    int cap = cap(player);
    if (held >= cap) {
      say(player, TextFormat.RED, Text.key(PairMessages.signatureKey(getSlot()) + ".full").with("cap", cap));
      return Outcome.MISSED;
    }
    int gain = Math.min(value(hand) * hand.amount(), cap - held);
    player.inventory().setMainHand(AdaptApi.platform().host().items().empty());
    if (!store.set(player, held + gain)) {
      player.inventory().setMainHand(before);
      return Outcome.MISSED;
    }
    last.put(player.uuid(), material);
    show(player);
    Loc at = player.location().add(0D, 1D, 0D);
    cue(at, new FxCue(CUE, FxArgs.builder().flag("broken", true).id("block", material.block()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.itemCrack(before), 10, 0.2D, 0.2D, 0.2D, 0.1D, 0.1D)
            .sound(Sounds.BLOCK_GRINDSTONE_USE, 0.7F, 1F));
    return Outcome.QUIET;
  }

  private Outcome burn(PlayerRef player, int level, Punch punch) {
    Config c = getConfig();
    double scale = punch.target() instanceof PlayerRef ? c.playerScale : 1D;
    EntityDamageByEntityEvent e = punch.hit();
    int held = held(player);
    if (held <= 0 || !store.set(player, held - Math.min(held, c.spendPerPunch))) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + byLevel(c.damageByLevel, level) * scale);
    CombatMath.pierce(e, byLevel(c.armorCutByLevel, level) * scale);
    show(player);
    ScrapMaterial material = last.getOrDefault(player.uuid(), ScrapMaterial.IRON);
    Loc at = punch.target().location().add(0D, punch.target().height() * 0.6D, 0D);
    cue(at, new FxCue(CUE, FxArgs.builder().id("block", material.block()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 4, 0.2D, 0.2D, 0.2D, 0.2D, 0.1D)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.6F, 1F)
            .sound(Sounds.BLOCK_ANVIL_HIT, 0.1F, 1.4F));
    return Outcome.QUIET;
  }

  private void show(PlayerRef player) {
    say(player, TextFormat.GOLD, Text.key(PairMessages.signatureKey(getSlot()) + ".held")
        .with("temper", held(player)).with("cap", cap(player)));
  }

  private static void say(PlayerRef player, TextFormat color, Text message) {
    HudStatus.show(player, color + message.resolve(player));
  }

  private record Armed(ItemRef item, long until) {
  }

  private record Breakdown(ItemRef item) {
  }

  private record Punch(EntityDamageByEntityEvent hit, LivingRef target) {
  }

  @ConfigDescription("Sneak and press swap-hands twice on a weapon, tool or armor piece to break it down into Temper. Bare-hand hits on hostile creatures burn it for extra damage that bites through armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Temper you can hold at levels 1, 2 and 3.", impact = "Higher values let you bank more breakdowns.")
    int[] capByLevel = {64, 128, 192};
    @ConfigDoc(value = "Damage one Temper adds to a bare-hand hit at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Share of the target's armor a Temper hit ignores at levels 1, 2 and 3.", impact = "Higher values bite through more armor.")
    double[] armorCutByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Temper one piece gives by material tier: leather, wood and gold; stone and chainmail; iron and copper; diamond; netherite.", impact = "Higher values make each breakdown worth more.")
    int[] temperByTier = {2, 3, 4, 6, 10};
    @ConfigDoc(value = "Temper added for each enchantment level on the broken piece.", impact = "Higher values make enchanted gear worth more.")
    int perEnchantLevel = 1;
    @ConfigDoc(value = "Temper one punch spends.", impact = "Higher values burn the store faster.")
    int spendPerPunch = 1;
    @ConfigDoc(value = "Milliseconds the second press has to follow the first.", impact = "Higher values give more time to confirm.")
    long confirmMillis = 2000L;
    @ConfigDoc(value = "Share of the damage bonus and the armor bite that works on players.", impact = "Lower values protect players more.")
    double playerScale = 0.5D;
  }
}
