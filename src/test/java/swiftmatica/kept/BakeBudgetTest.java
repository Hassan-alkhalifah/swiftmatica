package swiftmatica.kept;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class BakeBudgetTest {

    private static final long LIMIT = 3_000_000L;
    private final BakeBudget budget = new BakeBudget(LIMIT);

    private void work(long from, long nanos) {
        budget.start(from);
        budget.stop(from + nanos);
    }

    @Test
    @DisplayName("the first job of a frame may always start, so every column is kept eventually")
    void mayStart_firstJobOfFrame_alwaysAllowed() {
        assertTrue(budget.mayStart());
        work(0, LIMIT * 100);
        budget.nextFrame();
        assertTrue(budget.mayStart());
    }

    @Test
    @DisplayName("more jobs may start until the time of this frame is used up")
    void mayStart_afterLimit_refused() {
        work(50, LIMIT - 1);
        assertTrue(budget.mayStart());
        work(LIMIT * 7, 1);
        assertFalse(budget.mayStart());
    }

    @Test
    @DisplayName("a job stops when it and the jobs before it have used up the time of this frame")
    void mayGoOn_countsEarlierJobsOfTheFrame() {
        work(0, LIMIT / 2);
        budget.start(LIMIT * 5);
        assertTrue(budget.mayGoOn(LIMIT * 5 + LIMIT / 2 - 1));
        assertFalse(budget.mayGoOn(LIMIT * 5 + LIMIT / 2));
    }
}
