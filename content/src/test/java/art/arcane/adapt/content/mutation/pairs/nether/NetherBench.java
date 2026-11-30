package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.entity.PiglinBarterEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.mockito.Mockito;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** A {@link SignatureBench} in the Nether for one Nether-led pair, with helpers the Nether ability tests share. */
final class NetherBench {
  final SignatureBench bench;
  final String partner;
  private boolean mutated;

  NetherBench(Path data, Class<? extends SimpleSkill<?>> partnerSkill, String partner) {
    this.bench = new SignatureBench(data, List.of(SkillNether.class, partnerSkill));
    this.partner = partner;
    bench.world.environment(Environment.NETHER, 1L);
  }

  void close() {
    bench.close();
  }

  <S extends Signature<?>> S learn(AbilitySlot slot, int level, Class<S> type) {
    if (mutated) {
      bench.kit.learn("nether", partner, slot, level);
    } else {
      bench.ability("nether", partner, slot, level);
      mutated = true;
    }
    return bench.handler("nether", partner, slot, type);
  }

  void mutateOnly() {
    bench.kit.mutate("nether", partner);
    mutated = true;
  }

  /**
   * Gives the player an original of {@code skill} at {@code level}: stored on its line when the mutation keeps it,
   * else through the upgrade that fuses it.
   */
  void original(String skill, Id adaptation, int level) {
    Adaptation<?> original = AdaptApi.content().adaptation(adaptation).orElseThrow();
    Adaptation<?> holder = original;
    for (Adaptation<?> upgrade : SkillHost.of(bench.registry.getSkill(skill)).getUpgrades()) {
      if (upgrade instanceof SkillUpgrade<?> fusing && fusing.fuses(original)) {
        holder = fusing;
      }
    }
    bench.profile.getData().getSkillLine(skill).setAdaptation(holder, holder == original ? level : holder.getMaxLevel());
  }

  FakeLiving zombie(double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  /** A wither skull the player has just thrown, flying along {@code velocity} from {@code at}. */
  FakeProjectile skull(Loc at, Vec3 velocity) {
    FakeProjectile skull = bench.world.add(new FakeProjectile(Id.minecraft("wither_skull"), at));
    skull.setShooter(bench.player);
    skull.setVelocity(velocity);
    return skull;
  }

  /** A ghast's fireball at {@code at}. */
  FakeProjectile fireball(Loc at) {
    FakeLiving ghast = mob("ghast", at.x() + 10D, at.z());
    FakeProjectile fireball = bench.world.add(new FakeProjectile(Id.minecraft("fireball"), at));
    fireball.trait(EntityTrait.FIREBALL);
    fireball.setShooter(ghast);
    return fireball;
  }

  /** The fireball's blast hurting {@code victim} for {@code damage}. */
  EntityDamageByEntityEvent blast(FakeProjectile fireball, EntityRef victim, double damage) {
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, fireball, fireball.shooter(), DamageCause.ENTITY_EXPLOSION,
        Id.minecraft("fireball"), damage, false, FinalDamage.IDENTITY));
  }

  ProjectileLaunchEvent launch(FakeProjectile skull) {
    return bench.adapt.post(new ProjectileLaunchEvent(skull));
  }

  ProjectileHitEvent hitBlock(FakeProjectile skull, BlockRef block, BlockFace face) {
    return bench.adapt.post(new ProjectileHitEvent(skull, null, block, face));
  }

  ProjectileHitEvent hitEntity(FakeProjectile skull, EntityRef entity) {
    return bench.adapt.post(new ProjectileHitEvent(skull, entity, null, null));
  }

  /** Fire hurting the player, the moment Blaze Leech feeds on. */
  EntityDamageEvent burn(double damage) {
    return bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.FIRE, Id.minecraft("in_fire"), damage,
        FinalDamage.IDENTITY));
  }

  /** The player right-clicking the air with {@code item} in the main hand. */
  PlayerInteractEvent eat(String item) {
    FakeItem held = FakeItem.of(item);
    bench.player.holding(held);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, held, null,
        null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  /** Puts lava under the player and gives them Hellwalker, so they stride over it. */
  void lavaUnderfoot() {
    bench.upgrade("nether", Hellwalker.class, 1);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("lava"));
  }

  PlayerMoveEvent step(PlayerRef mover) {
    Loc to = mover.location();
    return bench.adapt.post(new PlayerMoveEvent(mover, to.add(0D, 0D, -1D), to));
  }

  /** The bench player as seen riding {@code mount}. */
  FakePlayer riding(FakeLiving mount) {
    FakePlayer rider = Mockito.spy(bench.player);
    Mockito.when(rider.vehicle()).thenReturn(mount);
    return rider;
  }

  /** Turns off an ordinary adaptation whose own effect would hide the ability's in a test. */
  static void disable(Id adaptation) {
    Adaptation<?> found = AdaptApi.content().adaptation(adaptation).orElseThrow();
    Object config = found.getConfig();
    ((AdaptationConfig) config).enabled = false;
  }

  FakeLiving mob(String type, double x, double z) {
    return bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, z)));
  }

  PiglinBarterEvent barter(String... paid) {
    disable(Id.adapt("nether/piglin_broker"));
    FakeLiving piglin = mob("piglin", 3.5D, 0.5D);
    List<ItemRef> outcome = new ArrayList<>();
    for (String type : paid) {
      outcome.add(FakeItem.of(type));
    }
    return bench.adapt.post(new PiglinBarterEvent(piglin, FakeItem.of("gold_ingot"), outcome));
  }

  BlockDropItemEvent drop(String broken, String... drops) {
    BlockRef block = bench.world.blockAt(new BlockPos(2, SignatureBench.Y, 0));
    List<ItemEntityRef> items = new ArrayList<>();
    for (String type : drops) {
      items.add(new FakeItemEntity(block.center(), FakeItem.of(type)));
    }
    return bench.adapt.post(new BlockDropItemEvent(bench.player, block, FakeBlockState.of(broken), items));
  }

  BlockRef stone(String type) {
    BlockPos pos = new BlockPos(2, SignatureBench.Y, 0);
    bench.world.set(pos, FakeBlockState.of(type));
    return bench.world.blockAt(pos);
  }

  static List<Id> types(List<ItemRef> items) {
    List<Id> types = new ArrayList<>();
    for (ItemRef item : items) {
      types.add(item.type());
    }
    return types;
  }

  static List<Id> dropped(BlockDropItemEvent e) {
    List<Id> types = new ArrayList<>();
    for (ItemEntityRef item : e.items()) {
      types.add(item.item().type());
    }
    return types;
  }
}
