package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Golemancy leading Nether, first ability: a golem with gold ingots in its home chest tosses one to a piglin near it
 * now and then. The piglin barters as if you had thrown it, so Piglin Broker can credit you.
 */
public final class GolemBarterer extends PairAbility<GolemBarterer.Config> {
  private static final Id GOLD = Id.minecraft("gold_ingot");
  private static final Id PIGLIN = Id.minecraft("piglin");
  private final Golems.Cooldowns golems = new Golems.Cooldowns();

  public GolemBarterer(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gold_ingot"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().tossMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().piglinsByLevel, level), 0), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    golems.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  void pulse(PlayerRef player) {
    if (getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    long now = System.currentTimeMillis();
    int tossed = 0;
    for (GolemHandle golem : Golems.near(owner, getConfig().radius, (GolemHandle h) -> golems.ready(h.id(), now))) {
      InventoryRef chest = Golems.homeChest(golem);
      if (chest == null || !chest.contains(GOLD, 1)) {
        continue;
      }
      MobRef body = golem.entity();
      int left = byLevel(getConfig().piglinsByLevel, use.level());
      double r = getConfig().piglinRadius;
      for (EntityRef near : body.nearbyEntities(r, r, r)) {
        if (left <= 0 || !chest.contains(GOLD, 1)) {
          break;
        }
        if (near instanceof LivingRef piglin && PIGLIN.equals(piglin.type()) && !piglin.isDead()) {
          if (chest.removeItem(GOLD, 1) != 1) {
            break;
          }
          ItemRef ingot = AdaptApi.platform().host().items().create(GOLD);
          if (Golems.toss(body, piglin.location().add(0, piglin.height() * 0.5D, 0), ingot.copy())) {
            body.lookAt(piglin.location());
            body.swingHand(Hand.MAIN_HAND);
            AdaptApi.scheduler().runEntity(piglin, () -> hand(owner, piglin, ingot), Golems.TOSS_TICKS, () -> hand(owner, body, ingot));
          } else {
            hand(owner, piglin, ingot);
          }
          left--;
          tossed++;
        }
      }
      if (left < byLevel(getConfig().piglinsByLevel, use.level())) {
        golems.start(golem.id(), now, byLevel(getConfig().tossMillisByLevel, use.level()));
      }
    }
    return tossed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /** Drops the ingot at {@code at} thrown by the owner, so a piglin picks it up and barters. */
  private static void hand(PlayerRef owner, EntityRef at, ItemRef ingot) {
    if (at.world() == null) {
      return;
    }
    ItemEntityRef gold = at.world().dropItemNaturally(at.location().position(), ingot);
    if (gold != null) {
      gold.setThrower(owner.uuid());
    }
  }

  @ConfigDescription("Golems with gold at home toss ingots to piglins near them to barter for you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time each golem waits between two tosses at levels 1, 2 and 3, in milliseconds.", impact = "Lower values barter more often.")
    long[] tossMillisByLevel = {10_000L, 8_000L, 5_000L};
    @ConfigDoc(value = "Most piglins one golem tosses to at a time at levels 1, 2 and 3.", impact = "Higher values barter with more piglins.")
    int[] piglinsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Blocks around the golem it looks for piglins.", impact = "Higher values reach farther piglins.")
    double piglinRadius = 8D;
    @ConfigDoc(value = "Blocks from you within which golems barter.", impact = "Higher values reach farther golems.")
    double radius = 96D;
  }
}
