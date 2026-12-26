package com.github.rahulsom.grooves.java;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static com.google.testing.compile.JavaFileObjects.forResource;

import javax.tools.JavaFileObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

@RunWith(JUnit4.class)
public class QueryProcessorTest {
    private static final String EAC_CLASS = "com.github.rahulsom.grooves.api.EventApplyOutcome";

    private static final JavaFileObject account = forResource("domains/Account.java");
    private static final JavaFileObject transaction = forResource("domains/Transaction.java");
    private static final JavaFileObject cashDeposit = forResource("domains/CashDeposit.java");
    private static final JavaFileObject cashWithdrawal = forResource("domains/CashWithdrawal.java");
    private static final JavaFileObject balance = forResource("domains/Balance.java");

    @Test
    public void testValid() {
        final var balanceQuery = forResource("valid/ValidESQuery.java");
        final var compilation = javac().withProcessors(new QueryProcessor())
                .compile(account, transaction, cashDeposit, cashWithdrawal, balance, balanceQuery);
        assertThat(compilation).succeededWithoutWarnings();
    }

    @Test
    public void testMethodMissing() {
        final var balanceQuery = forResource("invalid/MethodMissing.java");
        final var compilation = javac().withProcessors(new QueryProcessor())
                .compile(account, transaction, cashDeposit, cashWithdrawal, balance, balanceQuery);
        assertThat(compilation).failed();
        assertThat(compilation)
                .hadErrorContaining("Method not implemented\n    org.reactivestreams.Publisher<" + EAC_CLASS
                        + "> applyCashDeposit(domains.CashDeposit,domains.Balance)")
                .inFile(balanceQuery)
                .onLine(18)
                .atColumn(1);
    }

    @Test
    public void testIncorrectReturnType() {
        final var balanceQuery = forResource("invalid/IncorrectReturnType.java");
        final var compilation = javac().withProcessors(new QueryProcessor())
                .compile(account, transaction, cashDeposit, cashWithdrawal, balance, balanceQuery);
        assertThat(compilation).failed();
        assertThat(compilation)
                .hadErrorContaining("incompatible types: no instance(s) of type variable(s) T "
                        + "exist so that io.reactivex.rxjava3.core.Observable<T> conforms to ")
                .inFile(balanceQuery)
                .onLine(43)
                .atColumn(32);
    }
}
