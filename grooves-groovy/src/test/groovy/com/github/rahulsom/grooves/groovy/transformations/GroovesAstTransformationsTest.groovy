package com.github.rahulsom.grooves.groovy.transformations

import org.codehaus.groovy.control.MultipleCompilationErrorsException
import org.codehaus.groovy.control.messages.SyntaxErrorMessage
import org.junit.jupiter.api.Test
import org.reactivestreams.Publisher

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

import static org.junit.jupiter.api.Assertions.*
import static com.github.rahulsom.grooves.api.EventApplyOutcome.CONTINUE
import static io.reactivex.rxjava3.core.Flowable.concat
import static io.reactivex.rxjava3.core.Flowable.error
import static io.reactivex.rxjava3.core.Flowable.fromPublisher
import static io.reactivex.rxjava3.core.Flowable.just
import static io.reactivex.rxjava3.core.Flowable.never

class GroovesAstTransformationsTest {

    @Test
    void 'test valid events'() {
        def retval = new GroovyShell().evaluate(compose('/ValidES.groovy'))

        assertInstanceOf(Publisher, retval)
        fromPublisher(retval as Publisher).blockingFirst()
    }

    @Test
    void 'cancels a pending event handler publisher'() {
        def subscribed = new CountDownLatch(1)
        def cancelled = new CountDownLatch(1)
        def handlerThread = new AtomicReference<Thread>()
        def outcome = never()
                .doOnSubscribe {
                    handlerThread.set(Thread.currentThread())
                    subscribed.countDown()
                }
                .doOnCancel { cancelled.countDown() }
        def shell = new GroovyShell(new Binding(depositOutcome: outcome))
        def snapshot = fromPublisher(shell.evaluate(compose('/ValidES.groovy')) as Publisher).test()

        try {
            assert subscribed.await(5, TimeUnit.SECONDS)
            assert handlerThread.get().virtual
        } finally {
            snapshot.cancel()
        }
        assert cancelled.await(5, TimeUnit.SECONDS)
        snapshot.assertNoValues().assertNoErrors().assertNotComplete()
    }

    @Test
    void 'propagates a handler failure after its outcome'() {
        def failure = new IllegalStateException('deposit handler failed')
        def outcome = concat(just(CONTINUE), error(failure))
        def shell = new GroovyShell(new Binding(depositOutcome: outcome))

        fromPublisher(shell.evaluate(compose('/ValidES.groovy')) as Publisher)
                .test()
                .awaitDone(5, TimeUnit.SECONDS)
                .assertError(failure)
                .assertNoValues()
                .assertNotComplete()
    }

    @Test
    void 'test missing events'() {
        def exception = assertThrows(MultipleCompilationErrorsException) {
            new GroovyShell().evaluate(compose('/MissingEvents.groovy'))
        }

        assert exception.errorCollector.errorCount == 2

        def errors = exception.errorCollector.errors

        assert errors[0] instanceof SyntaxErrorMessage
        def message0 = (errors[0] as SyntaxErrorMessage).cause.message
        def expected0 = /Missing expected method .+Publisher<.+EventApplyOutcome>/ +
                / applyCashDeposit\(.+CashDeposit event, .+Balance snapshot\)\n.+/
        assert message0.matches(expected0)

        assert errors[1].class == SyntaxErrorMessage
        def message1 = (errors[1] as SyntaxErrorMessage).cause.message
        def expected1 = /Missing expected method .+Publisher<.+EventApplyOutcome>/ +
                / applyCashWithdrawal\(.+CashWithdrawal event, .+Balance snapshot\)\n.+/
        assert message1.matches(expected1)
    }

    private static int packageId = 0

    private String compose(String name) {
        "package test.p${packageId++};\n" +
                this.class.getResource('/domains.groovy').text +
                this.class.getResource(name).text
    }
}
