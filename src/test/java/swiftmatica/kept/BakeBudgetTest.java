package swiftmatica.kept;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BakeBudgetTest {

    private static final long LIMIT = 3_000_000L;

    @Test
    @DisplayName("the first job of a frame may always start, so every column is kept eventually")
    void mayStart_firstJobOfFrame_alwaysAllowed() {
        BakeBudget budget = new BakeBudget(LIMIT);
        assertTrue(budget.mayStart());
        budget.spent(LIMIT * 100);
        budget.nextFrame();
        assertTrue(budget.mayStart());
    }

    @Test
    @DisplayName("more jobs may start until the time of this frame is used up")
    void mayStart_afterLimit_refused() {
        BakeBudget budget = new BakeBudget(LIMIT);
        budget.spent(LIMIT - 1);
        assertTrue(budget.mayStart());
        budget.spent(1);
        assertFalse(budget.mayStart());
    }
}
