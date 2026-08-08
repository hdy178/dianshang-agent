package com.macro.mall.portal.agent.local;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathConstants;
import javax.xml.xpath.XPathFactory;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

class LocalPackagingContractTest {

    @Test
    void h2IsTestOnlyByDefaultAndRuntimeOnlyInLocalMavenProfile() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document pom = factory.newDocumentBuilder()
                .parse(new File(System.getProperty("basedir"), "pom.xml"));
        var xpath = XPathFactory.newInstance().newXPath();

        String defaultScope = (String) xpath.evaluate(
                "/project/dependencies/dependency[artifactId='h2']/scope/text()",
                pom, XPathConstants.STRING);
        String localScope = (String) xpath.evaluate(
                "/project/profiles/profile[id='local']/dependencies/dependency[artifactId='h2']/scope/text()",
                pom, XPathConstants.STRING);

        assertThat(defaultScope).isEqualTo("test");
        assertThat(localScope).isEqualTo("runtime");
    }
}
