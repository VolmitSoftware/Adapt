package art.arcane.adapt.mod.event;

import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The right clicks the mod hooks post for each packet sequence of one click, against what Paper 26.3 posts: the
 * use-item-on packet's click, then the use-item packet that follows it, a click on air, and the use-item packet that
 * follows a right click on an entity.
 */
class UseItemClicksTest {
    private static final BlockPos CLICKED = new BlockPos(10, 64, -3);
    private static final Vec3 OFFSET = new Vec3(0.5D, 1.0D, 0.25D);

    private final PlayerRef player = stub(PlayerRef.class);
    private final ItemRef item = stub(ItemRef.class);
    private final BlockRef block = stub(BlockRef.class);

    @Test
    void useItemOnPostsAnUndeniedRightClickOnTheBlock() {
        PlayerInteractEvent click = InteractHooks.blockClick(player, Hand.MAIN_HAND, item, block, BlockFace.UP, OFFSET);

        assertEquals(InteractAction.RIGHT_CLICK_BLOCK, click.action());
        assertEquals(UseResult.DEFAULT, click.useBlock());
        assertEquals(UseResult.DEFAULT, click.useItem());
        assertFalse(click.isCancelled());
        assertSame(block, click.clickedBlock());
        assertEquals(BlockFace.UP, click.clickedFace());
        assertEquals(OFFSET, click.clickedPosition());
        assertEquals(Hand.MAIN_HAND, click.hand());
    }

    @Test
    void theUseItemAfterItWithTheItemUnchangedPostsNothing() {
        assertTrue(InteractHooks.reusesBlockClick(true, CLICKED, InteractionHand.MAIN_HAND, true, CLICKED.immutable(),
            InteractionHand.MAIN_HAND));
    }

    @Test
    void theUseItemAfterItWithTheItemChangedPostsTheBlockWithItsUseDenied() {
        assertFalse(InteractHooks.reusesBlockClick(true, CLICKED, InteractionHand.MAIN_HAND, false, CLICKED, InteractionHand.MAIN_HAND));

        assertDeniedBlockClick(InteractHooks.useItemClick(player, Hand.MAIN_HAND, item, block, BlockFace.UP, OFFSET));
    }

    @Test
    void aUseItemOnAnotherBlockOrWithTheOtherHandIsAClickOfItsOwn() {
        assertFalse(InteractHooks.reusesBlockClick(true, CLICKED, InteractionHand.MAIN_HAND, true, CLICKED.above(),
            InteractionHand.MAIN_HAND));
        assertFalse(InteractHooks.reusesBlockClick(true, CLICKED, InteractionHand.MAIN_HAND, true, CLICKED, InteractionHand.OFF_HAND));
    }

    @Test
    void aUseItemOnAirPostsAnAirClickWithTheBlockUseDenied() {
        PlayerInteractEvent click = InteractHooks.useItemClick(player, Hand.OFF_HAND, item, null, null, null);

        assertEquals(InteractAction.RIGHT_CLICK_AIR, click.action());
        assertEquals(UseResult.DENY, click.useBlock());
        assertEquals(UseResult.DEFAULT, click.useItem());
        assertTrue(click.isCancelled());
        assertTrue(click.startsItemUse());
        assertNull(click.clickedBlock());
        assertNull(click.clickedFace());
        assertNull(click.clickedPosition());
        assertEquals(Hand.OFF_HAND, click.hand());
    }

    /** An entity click never fires the block click, so the use-item packet after it posts on the block behind the mob. */
    @Test
    void theUseItemAfterAnEntityClickPostsTheBlockBehindWithItsUseDenied() {
        assertFalse(InteractHooks.reusesBlockClick(false, CLICKED, InteractionHand.MAIN_HAND, true, CLICKED, InteractionHand.MAIN_HAND));

        assertDeniedBlockClick(InteractHooks.useItemClick(player, Hand.MAIN_HAND, item, block, BlockFace.UP, OFFSET));
    }

    /** Paper's second click on the block: cancelled, so handlers that ignore cancelled events never see it, yet it starts the item use. */
    private void assertDeniedBlockClick(PlayerInteractEvent click) {
        assertEquals(InteractAction.RIGHT_CLICK_BLOCK, click.action());
        assertEquals(UseResult.DENY, click.useBlock());
        assertEquals(UseResult.DEFAULT, click.useItem());
        assertTrue(click.isCancelled());
        assertTrue(click.startsItemUse());
        assertSame(block, click.clickedBlock());
        assertEquals(BlockFace.UP, click.clickedFace());
        assertEquals(OFFSET, click.clickedPosition());
        assertEquals(Hand.MAIN_HAND, click.hand());
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (Object proxy, Method method, Object[] args) -> {
            if (method.getName().equals("equals")) {
                return proxy == args[0];
            }
            if (method.getName().equals("hashCode")) {
                return System.identityHashCode(proxy);
            }
            if (method.getName().equals("toString")) {
                return type.getSimpleName();
            }
            throw new UnsupportedOperationException(method.getName());
        }));
    }
}
