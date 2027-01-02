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

package org.apereo.portal.spring.beans.factory.xml;

import java.beans.PropertyEditorSupport;
import java.util.StringTokenizer;

import org.junit.jupiter.api.Test;

import org.springframework.beans.BeansException;
import org.springframework.beans.PropertyBatchUpdateException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanIsNotAFactoryException;
import org.springframework.beans.factory.BeanNotOfRequiredTypeException;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.apereo.portal.spring.tests.sample.beans.LifecycleBean;
import org.apereo.portal.spring.tests.sample.beans.MustBeInitialized;
import org.apereo.portal.spring.tests.sample.beans.TestBean;
import org.apereo.portal.spring.tests.sample.beans.factory.DummyFactory;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Subclasses must initialize the bean factory and any other variables they need.
 *
 * @author Rod Johnson
 * @author Juergen Hoeller
 * @author Sam Brannen
 */
public abstract class AbstractBeanFactoryTests {

	protected abstract BeanFactory getBeanFactory();

	/**
	 * Roderick bean inherits from rod, overriding name only.
	 */
	@Test
	public void inheritance() {
		assertTrue(getBeanFactory().containsBean("rod"));
		assertTrue(getBeanFactory().containsBean("roderick"));
		TestBean rod = (TestBean) getBeanFactory().getBean("rod");
		TestBean roderick = (TestBean) getBeanFactory().getBean("roderick");
		assertTrue(rod != roderick, "not == ");
		assertTrue(rod.getName().equals("Rod"), "rod.name is Rod");
		assertTrue(rod.getAge() == 31, "rod.age is 31");
		assertTrue(roderick.getName().equals("Roderick"), "roderick.name is Roderick");
		assertTrue(roderick.getAge() == rod.getAge(), "roderick.age was inherited");
	}

	@Test
	public void getBeanWithNullArg() {
		assertThrows(IllegalArgumentException.class, () -> {
			getBeanFactory().getBean((String) null);
		});
	}

	/**
	 * Test that InitializingBean objects receive the afterPropertiesSet() callback
	 */
	@Test
	public void initializingBeanCallback() {
		MustBeInitialized mbi = (MustBeInitialized) getBeanFactory().getBean("mustBeInitialized");
		// The dummy business method will throw an exception if the
		// afterPropertiesSet() callback wasn't invoked
		mbi.businessMethod();
	}

	/**
	 * Test that InitializingBean/BeanFactoryAware/DisposableBean objects receive the
	 * afterPropertiesSet() callback before BeanFactoryAware callbacks
	 */
	@Test
	public void lifecycleCallbacks() {
		LifecycleBean lb = (LifecycleBean) getBeanFactory().getBean("lifecycle");
		assertEquals("lifecycle", lb.getBeanName());
		// The dummy business method will throw an exception if the
		// necessary callbacks weren't invoked in the right order.
		lb.businessMethod();
		assertTrue(!lb.isDestroyed(), "Not destroyed");
	}

	@Test
	public void findsValidInstance() {
		Object o = getBeanFactory().getBean("rod");
		assertTrue(o instanceof TestBean, "Rod bean is a TestBean");
		TestBean rod = (TestBean) o;
		assertTrue(rod.getName().equals("Rod"), "rod.name is Rod");
		assertTrue(rod.getAge() == 31, "rod.age is 31");
	}

	@Test
	public void getInstanceByMatchingClass() {
		Object o = getBeanFactory().getBean("rod", TestBean.class);
		assertTrue(o instanceof TestBean, "Rod bean is a TestBean");
	}

	@Test
	public void getInstanceByNonmatchingClass() {
		try {
			getBeanFactory().getBean("rod", BeanFactory.class);
			fail("Rod bean is not of type BeanFactory; getBeanInstance(rod, BeanFactory.class) should throw BeanNotOfRequiredTypeException");
		}
		catch (BeanNotOfRequiredTypeException ex) {
			// So far, so good
			assertTrue(ex.getBeanName().equals("rod"), "Exception has correct bean name");
			assertTrue(ex.getRequiredType().equals(BeanFactory.class), "Exception requiredType must be BeanFactory.class");
			assertTrue(TestBean.class.isAssignableFrom(ex.getActualType()), "Exception actualType as TestBean.class");
			assertTrue(ex.getActualType() == getBeanFactory().getBean("rod").getClass(), "Actual type is correct");
		}
	}

	@Test
	public void getSharedInstanceByMatchingClass() {
		Object o = getBeanFactory().getBean("rod", TestBean.class);
		assertTrue(o instanceof TestBean, "Rod bean is a TestBean");
	}

	@Test
	public void getSharedInstanceByMatchingClassNoCatch() {
		Object o = getBeanFactory().getBean("rod", TestBean.class);
		assertTrue(o instanceof TestBean, "Rod bean is a TestBean");
	}

	@Test
	public void getSharedInstanceByNonmatchingClass() {
		try {
			getBeanFactory().getBean("rod", BeanFactory.class);
			fail("Rod bean is not of type BeanFactory; getBeanInstance(rod, BeanFactory.class) should throw BeanNotOfRequiredTypeException");
		}
		catch (BeanNotOfRequiredTypeException ex) {
			// So far, so good
			assertTrue(ex.getBeanName().equals("rod"), "Exception has correct bean name");
			assertTrue(ex.getRequiredType().equals(BeanFactory.class), "Exception requiredType must be BeanFactory.class");
			assertTrue(TestBean.class.isAssignableFrom(ex.getActualType()), "Exception actualType as TestBean.class");
		}
	}

	@Test
	public void sharedInstancesAreEqual() {
		Object o = getBeanFactory().getBean("rod");
		assertTrue(o instanceof TestBean, "Rod bean1 is a TestBean");
		Object o1 = getBeanFactory().getBean("rod");
		assertTrue(o1 instanceof TestBean, "Rod bean2 is a TestBean");
		assertTrue(o == o1, "Object equals applies");
	}

	@Test
	public void prototypeInstancesAreIndependent() {
		TestBean tb1 = (TestBean) getBeanFactory().getBean("kathy");
		TestBean tb2 = (TestBean) getBeanFactory().getBean("kathy");
		assertTrue(tb1 != tb2, "ref equal DOES NOT apply");
		assertTrue(tb1.equals(tb2), "object equal true");
		tb1.setAge(1);
		tb2.setAge(2);
		assertTrue(tb1.getAge() == 1, "1 age independent = 1");
		assertTrue(tb2.getAge() == 2, "2 age independent = 2");
		assertTrue(!tb1.equals(tb2), "object equal now false");
	}

	@Test
	public void notThere() {
		assertThrows(BeansException.class, () -> {
			assertFalse(getBeanFactory().containsBean("Mr Squiggle"));
			getBeanFactory().getBean("Mr Squiggle");
		});
	}

	@Test
	public void validEmpty() {
		Object o = getBeanFactory().getBean("validEmpty");
		assertTrue(o instanceof TestBean, "validEmpty bean is a TestBean");
		TestBean ve = (TestBean) o;
		assertTrue(ve.getName() == null && ve.getAge() == 0 && ve.getSpouse() == null, "Valid empty has defaults");
	}

	public void xtestTypeMismatch() {
		try {
			getBeanFactory().getBean("typeMismatch");
			fail("Shouldn't succeed with type mismatch");
		}
		catch (BeanCreationException wex) {
			assertEquals("typeMismatch", wex.getBeanName());
			assertTrue(wex.getCause() instanceof PropertyBatchUpdateException);
			PropertyBatchUpdateException ex = (PropertyBatchUpdateException) wex.getCause();
			// Further tests
			assertTrue(ex.getExceptionCount() == 1, "Has one error ");
			assertTrue(ex.getPropertyAccessException("age") != null, "Error is for field age");
			assertTrue(ex.getPropertyAccessException("age").getPropertyChangeEvent().getNewValue().equals("34x"), "We have rejected age in exception");
		}
	}

	@Test
	public void grandparentDefinitionFoundInBeanFactory() throws Exception {
		TestBean dad = (TestBean) getBeanFactory().getBean("father");
		assertTrue(dad.getName().equals("Albert"), "Dad has correct name");
	}

	@Test
	public void factorySingleton() throws Exception {
		assertTrue(getBeanFactory().isSingleton("&singletonFactory"));
		assertTrue(getBeanFactory().isSingleton("singletonFactory"));
		TestBean tb = (TestBean) getBeanFactory().getBean("singletonFactory");
		assertTrue(tb.getName().equals(DummyFactory.SINGLETON_NAME), "Singleton from factory has correct name, not " + tb.getName());
		DummyFactory factory = (DummyFactory) getBeanFactory().getBean("&singletonFactory");
		TestBean tb2 = (TestBean) getBeanFactory().getBean("singletonFactory");
		assertTrue(tb == tb2, "Singleton references ==");
		assertTrue(factory.getBeanFactory() != null, "FactoryBean is BeanFactoryAware");
	}

	@Test
	public void factoryPrototype() throws Exception {
		assertTrue(getBeanFactory().isSingleton("&prototypeFactory"));
		assertFalse(getBeanFactory().isSingleton("prototypeFactory"));
		TestBean tb = (TestBean) getBeanFactory().getBean("prototypeFactory");
		assertTrue(!tb.getName().equals(DummyFactory.SINGLETON_NAME));
		TestBean tb2 = (TestBean) getBeanFactory().getBean("prototypeFactory");
		assertTrue(tb != tb2, "Prototype references !=");
	}

	/**
	 * Check that we can get the factory bean itself.
	 * This is only possible if we're dealing with a factory
	 * @throws Exception
	 */
	@Test
	public void getFactoryItself() throws Exception {
		assertNotNull(getBeanFactory().getBean("&singletonFactory"));
	}

	/**
	 * Check that afterPropertiesSet gets called on factory
	 * @throws Exception
	 */
	@Test
	public void factoryIsInitialized() throws Exception {
		TestBean tb = (TestBean) getBeanFactory().getBean("singletonFactory");
		assertNotNull(tb);
		DummyFactory factory = (DummyFactory) getBeanFactory().getBean("&singletonFactory");
		assertTrue(factory.wasInitialized(), "Factory was initialized because it implemented InitializingBean");
	}

	/**
	 * It should be illegal to dereference a normal bean as a factory.
	 */
	@Test
	public void rejectsFactoryGetOnNormalBean() {
		assertThrows(BeanIsNotAFactoryException.class, () -> {
			getBeanFactory().getBean("&rod");
		});
	}

	// TODO: refactor in AbstractBeanFactory (tests for AbstractBeanFactory)
	// and rename this class
	@Test
	public void aliasing() {
		BeanFactory bf = getBeanFactory();
		if (!(bf instanceof ConfigurableBeanFactory)) {
			return;
		}
		ConfigurableBeanFactory cbf = (ConfigurableBeanFactory) bf;

		String alias = "rods alias";
		try {
			cbf.getBean(alias);
			fail("Shouldn't permit factory get on normal bean");
		}
		catch (NoSuchBeanDefinitionException ex) {
			// Ok
			assertTrue(alias.equals(ex.getBeanName()));
		}

		// Create alias
		cbf.registerAlias("rod", alias);
		Object rod = getBeanFactory().getBean("rod");
		Object aliasRod = getBeanFactory().getBean(alias);
		assertTrue(rod == aliasRod);
	}


	public static class TestBeanEditor extends PropertyEditorSupport {

		@Override
		public void setAsText(String text) {
			TestBean tb = new TestBean();
			StringTokenizer st = new StringTokenizer(text, "_");
			tb.setName(st.nextToken());
			tb.setAge(Integer.parseInt(st.nextToken()));
			setValue(tb);
		}
	}

}
