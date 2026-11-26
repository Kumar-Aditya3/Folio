package com.folio.reader.ui.render

import java.util.concurrent.TimeUnit
import kotlin.test.*

class ReaderFindDomTest {
    @Test fun allThreeEnginesGenerateValidFindScripts() {
        for (script in listOf(PageEngine.js(0f, 1, 24f, 720),
            MulticolEngine.innerJs(0f, 0f, 0f, 0f, 0f, 0, diag = false),
            ContinuousEngine.js(0, 0f, desktopEvents = false))) {
            val process = ProcessBuilder("node", "--check").redirectErrorStream(true).start()
            process.outputStream.bufferedWriter().use { it.write(script) }
            check(process.waitFor(15, TimeUnit.SECONDS))
            assertEquals(0, process.exitValue(), process.inputStream.bufferedReader().readText())
        }
    }

    @Test fun literalOccurrenceResolvesInlineTextAndNeverClampsAMissingMatch() {
        val harness = """
const vm=require('node:vm'),assert=require('node:assert/strict');
let ranges=[],timers=[];
function text(value){return {nodeType:3,nodeValue:value};}
function element(tag,...children){const e={nodeType:1,tagName:tag,style:{},querySelectorAll:()=>[],setAttribute(k,v){this[k]=v;}};
  e.firstChild=children[0]||null;children.forEach((n,i)=>{n.nextSibling=children[i+1]||null;});return e;}
const third=text(' and red fox'),punct=text('[a+b]: x|y');
const root=element('DIV',element('STYLE',text('red fox red fox')),
  element('P',text('red '),element('EM',text('fox')),third),element('P',punct));
const document={querySelectorAll:()=>[],createElement:tag=>element(tag),createRange:()=>{
  let start,end;return {setStart(n,o){start=[n,o];},setEnd(n,o){end=[n,o];},surroundContents(mark){ranges.push({start,end,mark});}};}};
const context={document,window:{},getComputedStyle:()=>({display:'block'}),
  setTimeout:(fn,ms)=>{timers.push({fn,ms});return timers.length;},clearTimeout:()=>{}};
vm.createContext(context);vm.runInContext(require('node:fs').readFileSync(0,'utf8'),context);
let found=context.folioFindOccurrence([root],'red  fox',1);
assert.ok(found);assert.equal(ranges.length,2);assert.ok(ranges.every(r=>r.start[0]===third));
assert.deepEqual(ranges.map(r=>[r.start[1],r.end[1]]),[[9,12],[5,8]]);
assert.equal(found['data-folio-find'],'start');assert.equal(timers.at(-1).ms,4500);
ranges=[];assert.equal(context.folioFindOccurrence([root],'red fox',2),null);assert.equal(ranges.length,0);
ranges=[];assert.ok(context.folioFindOccurrence([root],'[a+b]: x|y',0));assert.ok(ranges.every(r=>r.start[0]===punct));
assert.equal(context.folioFindOccurrence([root],'a.*b',0),null,'regex punctuation must stay literal');
assert.equal(context.folioFindOccurrence([root],'   ',0),null);
assert.match(context.folioFindMessage('a:b|c',2,true),/^folio-find:\d+:found:2:a%3Ab%7Cc${'$'}/);
"""
        val process = ProcessBuilder("node", "-e", harness).redirectErrorStream(true).start()
        process.outputStream.bufferedWriter().use { it.write(ReaderFindDom.js) }
        check(process.waitFor(15, TimeUnit.SECONDS))
        assertEquals(0, process.exitValue(), process.inputStream.bufferedReader().readText())
    }

    @Test fun platformFeedbackKeepsQueryAndOccurrenceAndRejectsMalformedMessages() {
        assertEquals(Triple("a:b|c + d", 2, true), readerFindMessage("folio-find:19:found:2:a%3Ab%7Cc%20%2B%20d"))
        assertEquals(Triple("word", 0, false), readerFindMessage("folio-find:20:missing:0:word"))
        assertNull(readerFindMessage("folio-find:20:found:-1:word"))
        assertNull(readerFindMessage("folio-progress:0:1:2"))
    }

    @Test fun chapterScopesAndDesktopContinuationCopiesRemainPartOfFindLanding() {
        val continuous = ContinuousEngine.js(0, 0f, desktopEvents = false)
        val resolve = continuous.substringAfter("function seekResolve(t){").substringBefore("window.__folioSeekTo")
        assertTrue(resolve.indexOf("if(scoped&&!scope)return null;") < resolve.indexOf("folioFindOccurrence"))
        val desktop = PageEngine.js(0f, 1, 24f, 720).substringAfter("window.__folioSeekTo=function(t){")
        assertTrue(desktop.contains("folioFindOccurrence(kids.length?kids:[strip]"))
        assertTrue(desktop.contains("desktopTargetCopy(document.querySelectorAll('[data-folio-find=\"start\"]'))"))
        assertTrue(desktop.indexOf("folioFindMessage") < desktop.indexOf("var parts=str.split"), "Find must return before paragraph/fraction fallback")
    }
}
