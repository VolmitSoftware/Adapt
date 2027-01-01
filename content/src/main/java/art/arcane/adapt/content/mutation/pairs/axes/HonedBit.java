package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.crafting.CarriedSupply;
import art.arcane.adapt.content.adaptation.sword.SwordBladeLore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Crafting, third ability: sneak and right-click the air with an axe to spend one of its repair materials.
 * The next swings with that axe deal extra damage, cost no durability and each add an extra Sunder stack. The hone is
 * kept on the axe and only works for a player who holds the ability.
 */
public final class HonedBit extends PairAbility<HonedBit.Config> {
  private static final DataKey<Integer> HONE = DataKey.adapt("axes-honed-bit", DataCodecs.INT);
  private static final DataKey<String> LORE_KEY = DataKey.adapt("axes-honed-bit-lore", DataCodecs.STRING);
  private static final Id ARMOR_STAND = Id.minecraft("armor_stand");
  private static final Id DIAMOND = Id.minecraft("diamond");
  private static final long WEAR_WINDOW_TICKS = 2L;
  private final Map<UUID, Long> spared = new ConcurrentHashMap<>();

  public HonedBit(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    requires(SunderingCleave.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().hitsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level)), 2);
  }

  /** The material that repairs an axe of {@code axe}'s tier: planks, cobblestone, iron, gold or diamond. */
  static boolean repairs(Id axe, Id material) {
    String tool = axe.path();
    String item = material.path();
    if (!axe.isMinecraft() || !material.isMinecraft()) {
      return false;
    }
    if (tool.startsWith("wooden_")) {
      return item.endsWith("_planks");
    }
    if (tool.startsWith("stone_")) {
      return item.equals("cobblestone") || item.equals("cobbled_deepslate") || item.equals("blackstone");
    }
    if (tool.startsWith("iron_")) {
      return item.equals("iron_ingot");
    }
    if (tool.startsWith("golden_")) {
      return item.equals("gold_ingot");
    }
    return (tool.startsWith("diamond_") || tool.startsWith("netherite_")) && material.equals(DIAMOND);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_AIR || (e.hand() != null && e.hand() != Hand.MAIN_HAND)
        || !player.isSneaking() || !ItemKinds.isAxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit != null) {
      return honedHit(use, hit);
    }
    PlayerRef player = use.player();
    ItemRef axe = player.inventory().mainHand();
    if (axe == null || axe.isEmpty() || !ItemKinds.isAxe(axe)) {
      return Outcome.MISSED;
    }
    int hits = byLevel(getConfig().hitsByLevel, use.level());
    Integer held = axe.data().get(HONE);
    if (held != null && held >= hits) {
      return Outcome.MISSED;
    }
    Id type = axe.type();
    if (CarriedSupply.take(player, (ItemRef stack) -> repairs(type, stack.type()), 1) < 1) {
      return Outcome.MISSED;
    }
    ItemRef honed = axe.copy();
    mark(honed, hits);
    player.inventory().setMainHand(honed);
    Fx.cue(this, player, new FxCue(AxesDeclarations.CUE_HONED_EDGE, FxArgs.builder().flag("apply", true).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.CRIT, 8, 0D, 1.2D, 0D, 0.25D, 0.05D)
            .sound(Sounds.BLOCK_GRINDSTONE_USE, 0.4F, 1.4F));
    return Outcome.QUIET;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext swing = resolveMeleeContext(e, ItemKinds::isAxe);
    if (swing == null || !hasHone(swing.mainHand()) || ARMOR_STAND.equals(swing.target().type())) {
      return;
    }
    PlayerRef player = swing.attacker();
    LivingRef target = swing.target();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), Mutations.farmed(player, target), e);
  }

  /** One honed hit: the bonus damage, a wear-free swing, an extra Sunder stack and one hit off the count. */
  private Outcome honedHit(BlockUse use, EntityDamageByEntityEvent e) {
    PlayerRef player = use.player();
    LivingRef target = use.target();
    ItemRef axe = player.inventory().mainHand();
    Integer held = axe.data().get(HONE);
    if (target == null || held == null || held <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + byLevel(getConfig().damageByLevel, use.level()));
    spared.put(player.uuid(), AdaptApi.clock().tick());
    AxesKit.addSunder(player, target, getConfig().extraStacks);
    ItemRef next = axe.copy();
    mark(next, held - 1);
    player.inventory().setMainHand(next);
    Fx.cue(this, target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(AxesDeclarations.CUE_HONED_EDGE,
        FxArgs.builder().flag("apply", false).vector("from", player.location().position()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.15D, 0.05D));
    return Outcome.QUIET;
  }

  /** Honed hits and swings cost the axe nothing. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    Long hit = spared.get(player.uuid());
    if (hit == null || getActiveLevel(player) <= 0 || !ItemKinds.isAxe(e.item())) {
      return;
    }
    spared.remove(player.uuid());
    if (AdaptApi.clock().tick() - hit <= WEAR_WINDOW_TICKS) {
      e.setDamage(0);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    spared.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    spared.clear();
    super.unregister();
  }

  private static boolean hasHone(@Nullable ItemRef item) {
    if (item == null || item.isEmpty()) {
      return false;
    }
    Integer held = item.data().get(HONE);
    return held != null && held > 0;
  }

  /** Writes {@code hits} honed swings onto {@code axe}, or clears the hone at 0. */
  private void mark(ItemRef axe, int hits) {
    if (hits <= 0) {
      axe.data().remove(HONE);
      axe.setGlintOverride(null);
      SwordBladeLore.replace(axe, LORE_KEY, null, null);
      return;
    }
    axe.data().set(HONE, hits);
    axe.setGlintOverride(true);
    SwordBladeLore.replace(axe, LORE_KEY, null,
        TextFormat.GRAY + Text.key(PairMessages.signatureKey(getSlot()) + ".mark").resolve() + " " + hits);
  }

  @ConfigDescription("Spend one of an axe's repair materials to hone it: the next swings hit harder, cost no durability and add Sunder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Swings a hone lasts at levels 1, 2 and 3.", impact = "Higher values keep the edge longer per material.")
    int[] hitsByLevel = {32, 48, 64};
    @ConfigDoc(value = "Extra damage each honed swing deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Extra Sunder stacks each honed swing adds.", impact = "Higher values shred armor faster.")
    int extraStacks = 1;
  }
}
