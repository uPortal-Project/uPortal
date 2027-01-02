/*
 * Copyright 2002-2015 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// Changed by uPortal (see uPortal-spring-portlet/README.md)

package org.apereo.portal.spring.context;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.NoSuchMessageException;
import org.springframework.beans.factory.BeanFactory;
import org.apereo.portal.spring.beans.factory.xml.AbstractListableBeanFactoryTests;
import org.apereo.portal.spring.tests.sample.beans.LifecycleBean;
import org.apereo.portal.spring.tests.sample.beans.TestBean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Rod Johnson
 * @author Juergen Hoeller
 * @author Sam Brannen
 */
public abstract class AbstractApplicationContextTests extends AbstractListableBeanFactoryTests {

	/** Must be supplied as XML */
	public static final String TEST_NAMESPACE = "testNamespace";

	protected ConfigurableApplicationContext applicationContext;

	/** Subclass must register this */
	protected TestListener listener = new TestListener();

	protected TestListener parentListener = new TestListener();

	@BeforeEach
	public void setUp() throws Exception {
		this.applicationContext = createContext();
	}

	@Override
	protected BeanFactory getBeanFactory() {
		return applicationContext;
	}

	protected ApplicationContext getApplicationContext() {
		return applicationContext;
	}

	/**
	 * Must register a TestListener.
	 * Must register standard beans.
	 * Parent must register rod with name Roderick
	 * and father with name Albert.
	 */
	protected abstract ConfigurableApplicationContext createContext() throws Exception;

	@Test
	public void contextAwareSingletonWasCalledBack() throws Exception {
		ACATester aca = (ACATester) applicationContext.getBean("aca");
		assertTrue(aca.getApplicationContext() == applicationContext, "has had context set");
		Object aca2 = applicationContext.getBean("aca");
		assertTrue(aca == aca2, "Same instance");
		assertTrue(applicationContext.isSingleton("aca"), "Says is singleton");
	}

	@Test
	public void contextAwarePrototypeWasCalledBack() throws Exception {
		ACATester aca = (ACATester) applicationContext.getBean("aca-prototype");
		assertTrue(aca.getApplicationContext() == applicationContext, "has had context set");
		Object aca2 = applicationContext.getBean("aca-prototype");
		assertTrue(aca != aca2, "NOT Same instance");
		assertTrue(!applicationContext.isSingleton("aca-prototype"), "Says is prototype");
	}

	@Test
	public void parentNonNull() {
		assertTrue(applicationContext.getParent() != null, "parent isn't null");
	}

	@Test
	public void grandparentNull() {
		assertTrue(applicationContext.getParent().getParent() == null, "grandparent is null");
	}

	@Test
	public void overrideWorked() throws Exception {
		TestBean rod = (TestBean) applicationContext.getParent().getBean("rod");
		assertTrue(rod.getName().equals("Roderick"), "Parent's name differs");
	}

	@Test
	public void grandparentDefinitionFound() throws Exception {
		TestBean dad = (TestBean) applicationContext.getBean("father");
		assertTrue(dad.getName().equals("Albert"), "Dad has correct name");
	}

	@Test
	public void grandparentTypedDefinitionFound() throws Exception {
		TestBean dad = applicationContext.getBean("father", TestBean.class);
		assertTrue(dad.getName().equals("Albert"), "Dad has correct name");
	}

	@Test
	public void closeTriggersDestroy() {
		LifecycleBean lb = (LifecycleBean) applicationContext.getBean("lifecycle");
		assertTrue(!lb.isDestroyed(), "Not destroyed");
		applicationContext.close();
		if (applicationContext.getParent() != null) {
			((ConfigurableApplicationContext) applicationContext.getParent()).close();
		}
		assertTrue(lb.isDestroyed(), "Destroyed");
		applicationContext.close();
		if (applicationContext.getParent() != null) {
			((ConfigurableApplicationContext) applicationContext.getParent()).close();
		}
		assertTrue(lb.isDestroyed(), "Destroyed");
	}

	@Test
	public void messageSource() throws NoSuchMessageException {
		assertThrows(NoSuchMessageException.class, () -> {
			assertEquals("message1", applicationContext.getMessage("code1", null, Locale.getDefault()));
			assertEquals("message2", applicationContext.getMessage("code2", null, Locale.getDefault()));

			applicationContext.getMessage("code0", null, Locale.getDefault());
		});
	}

	@Test
	public void events() throws Exception {
		doTestEvents(this.listener, this.parentListener, new MyEvent(this));
	}

	@Test
	public void eventsWithNoSource() throws Exception {
		// See SPR-10945 Serialized events result in a null source
		MyEvent event = new MyEvent(this);
		ByteArrayOutputStream bos = new ByteArrayOutputStream();
		ObjectOutputStream oos = new ObjectOutputStream(bos);
		oos.writeObject(event);
		oos.close();
		event = (MyEvent) new ObjectInputStream(new ByteArrayInputStream(
				bos.toByteArray())).readObject();
		doTestEvents(this.listener, this.parentListener, event);
	}

	protected void doTestEvents(TestListener listener, TestListener parentListener,
			MyEvent event) {
		listener.zeroCounter();
		parentListener.zeroCounter();
		assertTrue(listener.getEventCount() == 0, "0 events before publication");
		assertTrue(parentListener.getEventCount() == 0, "0 parent events before publication");
		this.applicationContext.publishEvent(event);
		assertTrue(listener.getEventCount() == 1, "1 events after publication, not " + listener.getEventCount());
		assertTrue(parentListener.getEventCount() == 1, "1 parent events after publication");
	}

	@Test
	public void beanAutomaticallyHearsEvents() throws Exception {
		//String[] listenerNames = ((ListableBeanFactory) applicationContext).getBeanDefinitionNames(ApplicationListener.class);
		//assertTrue(Arrays.asList(listenerNames).contains("beanThatListens"), "listeners include beanThatListens");
		BeanThatListens b = (BeanThatListens) applicationContext.getBean("beanThatListens");
		b.zero();
		assertTrue(b.getEventCount() == 0, "0 events before publication");
		this.applicationContext.publishEvent(new MyEvent(this));
		assertTrue(b.getEventCount() == 1, "1 events after publication, not " + b.getEventCount());
	}


	@SuppressWarnings("serial")
	public static class MyEvent extends ApplicationEvent {

		public MyEvent(Object source) {
			super(source);
		}
	}

}
