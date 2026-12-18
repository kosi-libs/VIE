package org.kodein.arch.vie.demo.vie.vm

import org.kodein.arch.vie.VIE
import org.kodein.arch.vie.VIEMiddleware
import org.kodein.arch.vie.VIEViewModel
import org.kodein.arch.vie.demo.business.AppModule
import org.kodein.arch.vie.demo.business.repo.InMemoryTaskRepository
import org.kodein.arch.vie.demo.vie.EditTaskVIE
import org.kodein.arch.vie.demo.vie.TaskListVIE
import org.kodein.arch.vie.test.runVMTest
import org.kodein.di.inara.Binding
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotNull

/**
 * [VMFactory] wires each ViewModel to the middlewares its [AppModule] provides.
 *
 * `@DIFactory` resolves a constructor argument from, in order, an `arg<Argument>` function, the `with` value, the
 * parameter's own default value, and only then a module member. A default value on a ViewModel's `middlewares`
 * parameter would therefore win over the module's list, with no error: the factory would leave the module out, and
 * TimeMachine with it. These tests fail in that case, since the module's middleware is never attached to the ViewModel.
 */
class VMFactoryTest {

    private class Spy<Model : VIE.Model, Intent : VIE.Intent, Signal : VIE.Signal> : VIEMiddleware<Model, Intent, Signal> {
        var attachedTo: VIEViewModel<Model, Intent, Signal>? = null
            private set

        override fun onAttached(vm: VIEViewModel<Model, Intent, Signal>) {
            attachedTo = vm
        }
    }

    private val taskListSpy = Spy<TaskListVIE.Model, TaskListVIE.Intent, TaskListVIE.Signal>()
    private val editTaskSpy = Spy<EditTaskVIE.Model, EditTaskVIE.Intent, EditTaskVIE.Signal>()

    private val module = AppModule(
        taskRepo = Binding.single { InMemoryTaskRepository() },
        editTaskMiddlewares = Binding.provider { listOf(editTaskSpy) },
        taskListMiddlewares = Binding.provider { listOf(taskListSpy) },
    )

    @Test
    fun taskListVM_isBuiltWithTheModulesMiddlewares() = runVMTest(
        newVM = { VMFactory.TaskListVM(module) },
    ) {
        assertIs<TaskListVM>(assertNotNull(taskListSpy.attachedTo))
    }

    @Test
    fun editTaskVM_isBuiltWithTheModulesMiddlewares() = runVMTest(
        newVM = { VMFactory.EditTaskVM(module, with = null) },
    ) {
        assertIs<EditTaskVM>(assertNotNull(editTaskSpy.attachedTo))
    }
}
