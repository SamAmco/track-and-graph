package com.samco.trackandgraph.lua

import com.samco.trackandgraph.data.lua.LuaEngine
import com.samco.trackandgraph.data.lua.TestLuaVMFixtures
import com.samco.trackandgraph.data.lua.dto.LuaValueHandle
import com.samco.trackandgraph.data.lua.dto.LuaValueSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class LuaFunctionCallsTest {
    private val engine = mock<LuaEngine>()
    private val lock = TestLuaVMFixtures.createTestLuaVMLock()
    private val function = mock<LuaValueHandle>()

    @Test
    fun `calls use function affinity and preserve zero or multiple arguments`() = runTest {
        whenever(function.affinity).thenReturn(lock.affinity)
        whenever(engine.acquireVM(lock.affinity)).thenReturn(lock)
        val first = LuaValueSnapshot.StringValue("first")
        val second = LuaValueSnapshot.NumberValue(2.0)
        val result = mock<LuaValueHandle>()
        whenever(engine.callLuaFunction(lock, function)).thenReturn(result)
        whenever(engine.callLuaFunction(lock, function, first, second)).thenReturn(result)

        assertSame(result, engine.callLuaFunctionWithLock(function))
        assertSame(result, engine.callLuaFunctionWithLock(function, first, second))

        inOrder(engine) {
            verify(engine).acquireVM(lock.affinity)
            verify(engine).callLuaFunction(lock, function)
            verify(engine).releaseVM(lock)
            verify(engine).acquireVM(lock.affinity)
            verify(engine).callLuaFunction(lock, function, first, second)
            verify(engine).releaseVM(lock)
        }
    }

    @Test
    fun `failures and cancellation propagate after releasing the lock`() = runTest {
        whenever(function.affinity).thenReturn(lock.affinity)
        whenever(engine.acquireVM(lock.affinity)).thenReturn(lock)
        val failures = listOf(IllegalArgumentException("bad callback"), CancellationException("cancelled"))
        for (failure in failures) {
            doAnswer { throw failure }.whenever(engine).callLuaFunction(lock, function)
            try {
                engine.callLuaFunctionWithLock(function)
                fail("Expected callback failure")
            } catch (caught: Exception) {
                assertSame(failure, caught)
            }
        }
        verify(engine, times(2)).releaseVM(lock)
    }
}
