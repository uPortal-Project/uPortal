# Skinning uPortal

## Table of Contents

1.  [Creating a skin](#creating-a-skin)
2.  [Skin Configuration](#skin-configuration)
3.  [Special Notes](#special-notes)
    1.  [Dynamic Respondr Skin](#dynamic-respondr-skin)
    2.  [Page Effects](#page-effects)

## Creating a skin

Use [uPortal-start](https://github.com/uPortal-Project/uPortal-start) for a skin of your own:

1.  Run `./gradlew skinGenerate -DskinName=wolverine`. It writes these files into
    *overlays/uPortal/src/main/webapp/media/skins/respondr*:
    *   *wolverine.css*, the skin for languages written from left to right
    *   *wolverine-rtl.css*, the same for Arabic, Hebrew and others
    *   *wolverine/css/skin.css*, your colors and rules, which both load
    *   *wolverine/skin.xml*, the list of scripts and other stylesheets
2.  Set your colors in *wolverine/css/skin.css*.
3.  Set the preference `PREFdynamicSkinName` of the portlet `dynamic-respondr-skin` to `wolverine`.
4.  Deploy with `./gradlew tomcatDeploy`.
5.  Add the files to Git.

## Skin Configuration

The skin is plain CSS, so there is nothing to compile. Set the variables of uPortal on `:root`:

``` css
:root {
  --up-color1: #7a1f2b;
  --up-color3: #6a1b9a;
}
```

All names are in uPortal's *media/skins/respondr/common/css/variables.css*. Six colors matter most, and
their lighter and darker shades follow from them:

| Variable | Used for |
| --- | --- |
| `--up-color1` | Page header and tabs |
| `--up-color2` | Buttons of the skin and tab groups |
| `--up-color3` | Links |
| `--up-color4` | Text in the page footer |
| `--up-color5` | Background of the page footer |
| `--up-color6` | Borders of portlets |

Rules of your own come after uPortal's. Write properties such as `margin-inline-start` in place of
`margin-left`, and a rule also fits languages written from right to left.

The address of an image in a rule is relative to your *skin.css*. To change the picture behind the page,
write a rule and not a variable:

``` css
.portal #portalPageBody::before {
  background-image: url("../images/mine.png");
}
```

## Special Notes

### Dynamic Respondr Skin

The portlet's settings can replace the colors `--up-color1` to `--up-color6` of any skin while the portal
runs. It writes them into each page after the skin, and the shades follow. The text on these colors becomes
white or black, whichever is easier to read. Your skin can turn this on for its own colors, with
`--up-text-on-colors: automatic` on `:root`. A rule of your own skin gets the colors too if it uses the
variables:

``` css
.my-banner {
  background: var(--up-header-background-color);
  color: var(--up-header-text-color);
}
```

![Dynamic Respondr Skin Portlet Page](../../images/dynamic-respondr-skin.png)

### Default Skin

**Selecting a default skin for a user based on a user attribute can be done by following these steps:**
All bean should be creates into one file of *uPortal-webapp/src/main/resources/properties/contextOverrides/\*.xml*

***1. Create a bean that will map to user attribute*** 
```xml 
 <bean id="customskinServerName" class="org.apereo.portal.rendering.xslt.UserAttributeSkinMappingTransformerConfigurationSource">
    <property name="stylesheetDescriptorNames">
      <set>
        <value>Respondr</value>
      </set>
    </property>
    <property name="skinAttributeName" value="serverName" />
    <property name="attributeToSkinMap">
        <map>
            <entry key=".*\.example\.com" value="example.com" />
        </map>
    </property>
</bean>
```
***2. Specify the Stylesheet to apply***

List all stylesheet into `stylesheetDescriptorNames` to apply the skin customization in a tag `<value></value>`.
***3. Specify the User Attribute Name***

Modify `<property name="skinAttributeName" value="serverName" />` changing the value to the user attribute name to base the skin choice on.
***4. Map Attribute Value Patterns to Skin Names***
 
Add one `<entry key=".*\.example\.com" value="example.com" />` in the attributeToSkinMap for each mapped skin. The key is a regular expression pattern, the value is the name of the skin to set if the pattern matches.


**To selecting a default skin for a user based on group memebership can be done by using a such bean**

```xml
  <bean class="org.apereo.portal.rendering.xslt.UserGroupSkinMappingTransformerConfigurationSource">
    <property name="stylesheetDescriptorNames">
        <set>
          <value>Respondr</value>
        </set>
    </property>
    <property name="groupToSkinMap">
        <map>
            <entry key="pags.studends" value="students" />
            <entry key="pags.staff" value="staff" />
            <entry key="pags.faculty" value="staff" />
        </map>
    </property>
  </bean>
```
*Map Group Keys to Skin Names*

Add one `<entry key="pags.faculty" value="staff" />` in the groupToSkinMap for each mapped skin. The key is a uPortal group key, qualified with the group store name, the value is the name of the skin to set if the user is a deep member of the specified group.

**You can repeat theses steps to have several beans to map skin on different criteria**

**Last Step**
To apply your customization create a bean that will reference your beans and integrate them into the renderingPipeline process :
```xml
  <util:list id="customSkinsTransformers">
    <ref bean="guestskinTransformer"/>
    <ref bean="defaultskinTransformer"/>
    <ref bean="agriSkinTransformer"/>
  </util:list>
```
- The id should not be changed as it permit to override the default empty configuration
- Add all your referenced bean created (they should have a unique id) as a `<ref bean="ID"/>`
- The order is important as the skin name property will be overriden by each beans defined, the order follow their position into this bean. 
 
### Page Effects

Portal background color and image can have special effects applied.
Setting `--up-portal-page-body-background-image-filter` allows for any combination [css filters](https://developer.mozilla.org/en-US/docs/Web/CSS/filter) to be applied.

![No background effect](../../images/background-filter-none.png)

![Sepia background effect](../../images/background-filter-sepia.png)
