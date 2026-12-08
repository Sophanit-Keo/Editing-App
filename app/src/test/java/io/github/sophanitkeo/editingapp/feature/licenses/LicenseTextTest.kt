package io.github.sophanitkeo.editingapp.feature.licenses

import io.github.sophanitkeo.editingapp.feature.licenses.LicenseBlock.Divider
import io.github.sophanitkeo.editingapp.feature.licenses.LicenseBlock.Heading
import io.github.sophanitkeo.editingapp.feature.licenses.LicenseBlock.Paragraph
import org.junit.Assert.assertEquals
import org.junit.Test

/** License texts written for a fixed-width page, laid out for a phone's screen. */
class LicenseTextTest {

    @Test
    fun `lines wrapped by hand join up, and blank lines end paragraphs`() {
        val text = """
            The goals of the Open Font License (OFL) are to stimulate worldwide
            development of collaborative font projects.

            The OFL allows the licensed fonts to be used, studied, modified and
            redistributed freely as long as they are not sold by themselves.
        """.trimIndent()

        assertEquals(
            listOf(
                Paragraph(
                    "The goals of the Open Font License (OFL) are to stimulate worldwide " +
                        "development of collaborative font projects.",
                ),
                Paragraph(
                    "The OFL allows the licensed fonts to be used, studied, modified and " +
                        "redistributed freely as long as they are not sold by themselves.",
                ),
            ),
            LicenseText.layOut(text),
        )
    }

    @Test
    fun `headings are lines in capitals, short first lines in capitals, and lines between rules`() {
        val text = """
            Copyright 2010 by Dharma Type.


            -----------------------------------------------------------
            SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007
            -----------------------------------------------------------

            PREAMBLE
            The goals of the Open Font License (OFL) are to stimulate worldwide
            development of collaborative font projects.

            TERMINATION
            This license becomes null and void if any of the above conditions are
            not met.
        """.trimIndent()

        assertEquals(
            listOf(
                Paragraph("Copyright 2010 by Dharma Type."),
                Divider,
                Heading("SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007"),
                Heading("PREAMBLE"),
                Paragraph(
                    "The goals of the Open Font License (OFL) are to stimulate worldwide " +
                        "development of collaborative font projects.",
                ),
                Heading("TERMINATION"),
                Paragraph("This license becomes null and void if any of the above conditions are not met."),
            ),
            LicenseText.layOut(text),
        )
    }

    @Test
    fun `paragraphs in capitals stay paragraphs`() {
        val text = """
            THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
            "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
            LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY.

               END OF TERMS AND CONDITIONS

            DISCLAIMER
            THE FONT SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
            EXPRESS OR IMPLIED.
        """.trimIndent()

        assertEquals(
            listOf(
                Paragraph(
                    "THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS \"AS IS\" AND ANY EXPRESS " +
                        "OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY.",
                ),
                Heading("END OF TERMS AND CONDITIONS"),
                Heading("DISCLAIMER"),
                Paragraph("THE FONT SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED."),
            ),
            LicenseText.layOut(text),
        )
    }

    @Test
    fun `line breaks made on purpose stay`() {
        val text = """
            Checker Framework qualifiers
            Copyright 2004-present by the Checker Framework developers

            met:

                * Redistributions of source code must retain the above copyright
            notice, this list of conditions and the following disclaimer.
                * Redistributions in binary form must reproduce the above
            copyright notice, this list of conditions and the following disclaimer.

                  (a) You must give any other recipients of the Work or
                      Derivative Works a copy of this License; and
        """.trimIndent()

        assertEquals(
            listOf(
                Paragraph("Checker Framework qualifiers\nCopyright 2004-present by the Checker Framework developers"),
                Paragraph("met:"),
                Paragraph(
                    "* Redistributions of source code must retain the above copyright notice, this list of " +
                        "conditions and the following disclaimer.\n* Redistributions in binary form must reproduce " +
                        "the above copyright notice, this list of conditions and the following disclaimer.",
                ),
                Paragraph("(a) You must give any other recipients of the Work or Derivative Works a copy of this License; and"),
            ),
            LicenseText.layOut(text),
        )
    }

    @Test
    fun `items numbered in roman numerals start their own lines`() {
        val text = """
            Copyright and Related Rights include, but are not limited to, the
            following:

              i. the right to reproduce, adapt, distribute, perform, display,
                 communicate, and translate a Work;
             ii. moral rights retained by the original author(s) and/or performer(s);
            iii. publicity and privacy rights pertaining to a person's image or
                 likeness depicted in a Work;
        """.trimIndent()

        assertEquals(
            listOf(
                Paragraph("Copyright and Related Rights include, but are not limited to, the following:"),
                Paragraph(
                    "i. the right to reproduce, adapt, distribute, perform, display, communicate, and translate a " +
                        "Work;\nii. moral rights retained by the original author(s) and/or performer(s);\niii. " +
                        "publicity and privacy rights pertaining to a person's image or likeness depicted in a Work;",
                ),
            ),
            LicenseText.layOut(text),
        )
    }

    @Test
    fun `comment lines keep their line breaks`() {
        val text = """
            #  The BSD License
            #  http://opensource.org/licenses/bsd-license.php
            #  Copyright (C) 2006-2008, Google Inc.
            #
            #  All rights reserved.
        """.trimIndent()

        assertEquals(
            listOf(
                Paragraph(
                    "#  The BSD License\n#  http://opensource.org/licenses/bsd-license.php\n" +
                        "#  Copyright (C) 2006-2008, Google Inc.\n#\n#  All rights reserved.",
                ),
            ),
            LicenseText.layOut(text),
        )
    }

    @Test
    fun `rules become one divider, with none at the start or the end`() {
        val text = """
            ----------------------------------------
            Dagger

            Licensed under the Apache License.

            ----------------------------------------
            ========================================
            Guava

            Licensed under it too.
            ----------------------------------------

        """.trimIndent()

        assertEquals(
            listOf(
                Heading("Dagger"),
                Paragraph("Licensed under the Apache License."),
                Divider,
                Heading("Guava"),
                Paragraph("Licensed under it too."),
            ),
            LicenseText.layOut(text),
        )
    }

    @Test
    fun `windows line ends and page breaks`() {
        assertEquals(
            listOf(Paragraph("First line second line"), Paragraph("Next page")),
            LicenseText.layOut("First line\r\nsecond line\r\n\u000C\r\nNext page\r\n"),
        )
        assertEquals(emptyList<LicenseBlock>(), LicenseText.layOut(""))
    }
}
