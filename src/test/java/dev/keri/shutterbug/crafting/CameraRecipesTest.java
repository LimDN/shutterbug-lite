package dev.keri.shutterbug.crafting;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The guard is about camera data, not about the spyglass material, so the whole matrix is worth pinning
 * down: the vanilla recipe has to craft, and a camera may only ever come out of its own recipe.
 */
class CameraRecipesTest {

    @Test
    void plainSpyglassRecipesCraftNormally() {
        assertFalse(CameraRecipes.refuse(false, false, false), "amethyst plus copper is nobody's business");
    }

    @Test
    void ourOwnRecipeMayMintACamera() {
        assertFalse(CameraRecipes.refuse(false, true, true), "ISI IMI IOI with a raw spyglass has to work");
    }

    /** A camera laid in the S slot would be eaten and replaced by a default-specification one. */
    @Test
    void cameraDataIsNeverAnIngredient() {
        assertTrue(CameraRecipes.refuse(true, false, false));
        assertTrue(CameraRecipes.refuse(true, true, true), "not even inside our own grid");
    }

    /** Somebody else's recipe handing out camera data would mint a specification for free. */
    @Test
    void anotherRecipeMayNotProduceCameraData() {
        assertTrue(CameraRecipes.refuse(false, true, false));
    }
}
