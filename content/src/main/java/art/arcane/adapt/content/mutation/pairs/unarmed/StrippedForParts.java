package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Crafting, second ability: a mob you throw with Seismic Throw or finish with Unbroken Combo loses every
 * armor piece and its held weapon for good. The pieces burst into shrapnel that hurts the creatures around it, and the
 * scrap of a natural mob feeds your Scrap Temper store.
 */
public final class StrippedForParts extends HurlAbility<StrippedForParts.Config> {
  static final Id CUE = UnarmedDeclarations.cue("stripped_for_parts");
  private static final int PRUNE_AT = 256;
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST,
      EquipmentSlot.LEGS, EquipmentSlot.FEET);
  private static final List<EquipmentSlot> HANDS = List.of(EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND);
  private static final double DROP_REACH = 2D;

  /** Thrown mob, then the tick its landing watch runs out; one throw is told by both the hit and the grab. */
  private final Map<UUID, Long> following = new ConcurrentHashMap<>();
  /** Mob, then the hand items a sneaking combo hit saw on it, until the end of the next tick. */
  private final Map<UUID, Noted> noted = new ConcurrentHashMap<>();

  public StrippedForParts(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().temperShareByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    following.clear();
    noted.clear();
    super.unregister();
  }

  @Override
  protected void thrown(PlayerRef player, LivingRef target) {
    long now = AdaptApi.clock().tick();
    Long until = following.get(target.uuid());
    if ((until != null && until >= now) || !strippable(player, target)) {
      return;
    }
    if (following.size() > PRUNE_AT) {
      following.values().removeIf((Long ends) -> ends < now);
    }
    following.put(target.uuid(), now + getConfig().maxFlightTicks);
    Flight.follow(target, getConfig().maxFlightTicks, (Flight flight) -> {
      if (!flight.landed()) {
        return false;
      }
      following.remove(target.uuid());
      fire(player, target, target.location(), false, new Strip(target));
      return true;
    });
  }

  /**
   * Unbroken Combo's finisher knocks the held item loose before this ability hears of it, so a sneaking combo hit
   * notes what the mob holds first, and the finisher then takes that item back for the scrap.
   */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void onStrike(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || !player.isSneaking() || getActiveLevel(player) <= 0 || UnarmedKit.combo(player) == null
        || !strippable(player, victim)) {
      return;
    }
    Map<EquipmentSlot, ItemRef> items = new EnumMap<>(EquipmentSlot.class);
    for (EquipmentSlot slot : HANDS) {
      ItemRef item = victim.equipment(slot);
      if (ScrapMaterial.of(item) != null) {
        items.put(slot, item.copy());
      }
    }
    if (items.isEmpty()) {
      noted.remove(victim.uuid());
      return;
    }
    if (noted.size() > PRUNE_AT) {
      long now = AdaptApi.clock().tick();
      noted.values().removeIf((Noted note) -> note.until() < now);
    }
    noted.put(victim.uuid(), new Noted(items, AdaptApi.clock().tick() + 1L));
  }

  /** A combo finisher strips the mob at once. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void onFinish(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || getActiveLevel(player) <= 0) {
      return;
    }
    UnbrokenCombo combo = UnarmedKit.combo(player);
    if (combo != null && combo.finished(player, e) && strippable(player, victim)) {
      fire(player, victim, victim.location(), false, new Strip(victim));
    }
  }

  /** Mobs only: never players, armor stands or the player's own pets. */
  private boolean strippable(PlayerRef player, LivingRef target) {
    return !(target instanceof PlayerRef) && !target.has(EntityTrait.ARMOR_STAND) && target.tameOwner() == null
        && target.isValid() && !target.isDead() && canDamageTarget(player, target);
  }

  @Override
  public Outcome run(BlockUse use) {
    Strip strip = context(Strip.class);
    PlayerRef player = use.player();
    if (strip == null || !strippable(player, strip.mob())) {
      return Outcome.MISSED;
    }
    LivingRef mob = strip.mob();
    List<ItemRef> pieces = take(mob);
    if (pieces.isEmpty()) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    Loc at = mob.location();
    double shrapnel = 0D;
    int heaviest = 0;
    ScrapMaterial heavy = ScrapMaterial.IRON;
    for (ItemRef piece : pieces) {
      ScrapMaterial material = ScrapMaterial.of(piece);
      shrapnel += byLevel(c.shrapnelByTier, material.tier() + 1);
      if (material.tier() >= heaviest) {
        heaviest = material.tier();
        heavy = material;
      }
    }
    double radius = byLevel(c.radiusByLevel, use.level());
    for (LivingRef foe : UnarmedKit.foes(this, player, at, radius, UnarmedKit.MAX_CREATURES)) {
      if (!foe.uuid().equals(mob.uuid())) {
        AbilityDamage.deal(foe, shrapnel, player);
      }
    }
    feed(player, mob, pieces, use.level());
    Id block = heavy.block();
    int count = pieces.size();
    cue(at.add(0D, mob.height() * 0.5D, 0D), new FxCue(CUE, FxArgs.builder().id("block", block).integer("pieces", count)
            .number("radius", radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.itemCrack(pieces.get(0)), 8 + count * 2, 0.4D, 0.4D, 0.4D, 0.2D, 0.1D)
            .sound(Sounds.ENTITY_ITEM_BREAK, 0.6F, 0.9F)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.3F, 1.3F));
    return Outcome.QUIET;
  }

  /**
   * Clears every armor slot and hand of the mob that holds a weapon, tool or armor piece, and returns what was in
   * them. A hand a finisher just emptied counts through what the combo hit noted, and the item it dropped is removed.
   */
  private List<ItemRef> take(LivingRef mob) {
    List<ItemRef> pieces = new ArrayList<>();
    Noted note = noted.remove(mob.uuid());
    for (EquipmentSlot slot : ARMOR) {
      clear(mob, slot, pieces);
    }
    for (EquipmentSlot slot : HANDS) {
      if (!clear(mob, slot, pieces) && note != null && note.until() >= AdaptApi.clock().tick()
          && note.items().containsKey(slot) && !ItemKinds.isItem(mob.equipment(slot))) {
        ItemRef taken = note.items().get(slot);
        pieces.add(taken);
        destroyDropped(mob, taken);
      }
    }
    return pieces;
  }

  private static boolean clear(LivingRef mob, EquipmentSlot slot, List<ItemRef> pieces) {
    ItemRef item = mob.equipment(slot);
    if (ScrapMaterial.of(item) == null) {
      return false;
    }
    pieces.add(item.copy());
    mob.setEquipment(slot, AdaptApi.platform().host().items().empty());
    mob.setEquipmentDropChance(slot, 0F);
    return true;
  }

  /** A finisher's knocked-loose copy of {@code item} lying at the mob's feet is destroyed with the rest. */
  private static void destroyDropped(LivingRef mob, ItemRef item) {
    Loc at = mob.location();
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), DROP_REACH, DROP_REACH, DROP_REACH),
        (EntityRef candidate) -> candidate instanceof ItemEntityRef)) {
      if (entity instanceof ItemEntityRef dropped && dropped.item().isSimilar(item)) {
        dropped.remove();
        return;
      }
    }
  }

  /** The scrap of a natural mob adds each piece's Temper value, at the share this level keeps. */
  private void feed(PlayerRef player, LivingRef mob, List<ItemRef> pieces, int level) {
    ScrapTemper temper = PairAbility.owned(Signature.id(new MutationSlot(getSlot().pair(), AbilitySlot.FIRST)), ScrapTemper.class);
    if (temper == null || temper.getActiveLevel(player) <= 0 || Mutations.farmed(player, mob)) {
      return;
    }
    int value = 0;
    for (ItemRef piece : pieces) {
      value += temper.value(piece);
    }
    temper.add(player, (int) Math.round(value * byLevel(getConfig().temperShareByLevel, level)));
  }

  private record Strip(LivingRef mob) {
  }

  private record Noted(Map<EquipmentSlot, ItemRef> items, long until) {
  }

  @ConfigDescription("A mob you throw or finish loses its armor and weapon. The pieces hit everything near it and feed your Temper.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the mob the shrapnel reaches at levels 1, 2 and 3.", impact = "Higher values cut more of the crowd.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Shrapnel damage one piece deals by material tier: leather, wood and gold; stone and chainmail; iron and copper; diamond; netherite.", impact = "Higher values hurt more per piece.")
    double[] shrapnelByTier = {2D, 3D, 4D, 6D, 8D};
    @ConfigDoc(value = "Share of each piece's Scrap Temper value you keep at levels 1, 2 and 3.", impact = "Higher values refill Temper faster.")
    double[] temperShareByLevel = {0.5D, 1D, 1D};
    @ConfigDoc(value = "Most ticks a thrown mob is watched for its landing.", impact = "Higher values follow longer throws.")
    int maxFlightTicks = 100;
  }
}
