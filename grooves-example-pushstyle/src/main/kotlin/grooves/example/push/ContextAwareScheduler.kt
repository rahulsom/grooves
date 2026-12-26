package grooves.example.push

import io.reactivex.rxjava3.core.Scheduler
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.disposables.Disposable
import io.reactivex.rxjava3.internal.schedulers.NewThreadWorker
import io.reactivex.rxjava3.internal.schedulers.RxThreadFactory
import java.util.concurrent.TimeUnit

/**
 * This and [ContextManager] are based on
 * [http://akarnokd.blogspot.com/2015/05/schedulers-part-1.html](http://akarnokd.blogspot.com/2015/05/schedulers-part-1.html).
 *
 * This allows to create an execution context for RxJava 3 to simulate [ThreadLocal] in a way
 * that works for RxJava even though RxJava manages threads differently.
 */
object ContextAwareScheduler : Scheduler() {
    private val worker = NewThreadWorker(RxThreadFactory("ContextAwareScheduler"))

    override fun createWorker(): Worker = ContextAwareWorker(worker)

    internal class ContextAwareWorker(
        private val worker: NewThreadWorker,
    ) : Worker() {
        private val tracking = CompositeDisposable()

        override fun schedule(
            runnable: Runnable,
            delay: Long,
            unit: TimeUnit,
        ): Disposable {
            if (isDisposed) {
                return Disposable.disposed()
            }

            val context = ContextManager.get()
            val contextAwareRunnable = {
                if (context != null) {
                    ContextManager.set(context)
                }
                runnable.run()
            }

            return worker.scheduleActual(contextAwareRunnable, delay, unit, tracking)
        }

        override fun isDisposed() = tracking.isDisposed

        override fun dispose() = tracking.dispose()
    }
}