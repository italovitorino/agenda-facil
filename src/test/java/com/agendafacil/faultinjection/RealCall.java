package com.agendafacil.faultinjection;

import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;

/**
 * Executa a operação real de um bean espionado com {@code @MockitoSpyBean}.
 * <p>
 * Os repositórios Spring Data são proxies JDK. Nesse caso, o spy é criado sobre a interface e
 * delega ao bean original pela <i>default answer</i>, de modo que {@code invocation.callRealMethod()}
 * não se aplica. Invocar a default answer reproduz exatamente a chamada real, o que permite
 * injetar a falha <b>depois</b> de a operação ter efeito no banco (falha parcial).
 */
final class RealCall {

    private RealCall() {
    }

    static Object proceed(InvocationOnMock invocation) throws Throwable {
        return Mockito.mockingDetails(invocation.getMock())
                .getMockCreationSettings()
                .getDefaultAnswer()
                .answer(invocation);
    }
}
