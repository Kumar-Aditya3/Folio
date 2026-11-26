package com.folio.reader.ui.render

/** Literal occurrence targeting shared by Android pagination, desktop pagination and scroll. */
internal object ReaderFindDom {
    val js = """
function folioClearFind(roots){
  var all=[document].concat(roots||[]);
  all.forEach(function(root){
    if(!root||!root.querySelectorAll)return;
    [].slice.call(root.querySelectorAll('[data-folio-find]')).forEach(function(mark){
      var parent=mark.parentNode;if(!parent)return;
      while(mark.firstChild)parent.insertBefore(mark.firstChild,mark);
      parent.removeChild(mark);parent.normalize();
    });
  });
}
function folioFindOccurrence(roots,query,occurrence){
  clearTimeout(window.__folioFindTimer);folioClearFind(window.__folioFindRoots);folioClearFind(roots);
  window.__folioFindRoots=roots;
  try{
  var term=String(query||'').replace(/\s+/g,' ').trim();if(!term)return null;
  var pieces=[],segments=[],length=0,lastSpace=true;
  function space(){if(length&&!lastSpace){pieces.push(' ');length++;lastSpace=true;}}
  function walk(node){
    if(node.nodeType===3){
      var value=node.nodeValue||'',re=/\s+|\S+/g,m;
      while((m=re.exec(value))){
        if(/^\s/.test(m[0])){space();continue;}
        pieces.push(m[0]);segments.push({node:node,start:length,end:length+m[0].length,offset:m.index});
        length+=m[0].length;lastSpace=false;
      }
      return;
    }
    if(node.nodeType!==1&&node.nodeType!==9&&node.nodeType!==11)return;
    var tag=node.tagName||'';
    if(/^(SCRIPT|STYLE|NOSCRIPT|TEMPLATE)${'$'}/.test(tag)||node.hidden||node.id==='folio-overlay-root')return;
    if(node.nodeType===1&&getComputedStyle(node).display==='none')return;
    var block=/^(P|DIV|SECTION|ARTICLE|BLOCKQUOTE|LI|H[1-6]|BR|TR)${'$'}/.test(tag);
    if(block)space();
    for(var child=node.firstChild;child;child=child.nextSibling)walk(child);
    if(block)space();
  }
  roots.forEach(function(root){walk(root);space();});
  var text=pieces.join('');
  var escaped=term.replace(/[.*+?^${'$'}{}()|[\]\\]/g,'\\${'$'}&');
  var re=new RegExp(escaped,'igu'),match=null;
  for(var n=0;n<=Math.max(0,occurrence||0);n++){match=re.exec(text);if(!match)return null;}
  var from=match.index,to=from+match[0].length,marks=[];
  // Wrap only the matching text runs. No browser selection means no accidental note/selection tool.
  for(var i=segments.length-1;i>=0;i--){
    var s=segments[i];if(s.end<=from||s.start>=to)continue;
    var range=document.createRange();range.setStart(s.node,s.offset+Math.max(0,from-s.start));
    range.setEnd(s.node,s.offset+Math.min(s.end,to)-s.start);
    var mark=document.createElement('mark');mark.setAttribute('data-folio-find','match');
    mark.style.cssText='display:inline!important;background:#ffe08a!important;color:#151a20!important;font:inherit!important;padding:0!important;margin:0!important;border:0!important;';
    range.surroundContents(mark);marks.unshift(mark);
  }
  if(!marks.length)return null;
  marks[0].setAttribute('data-folio-find','start');
  window.__folioFindTimer=setTimeout(function(){folioClearFind(roots);},4500);
  return marks[0];
  }catch(e){folioClearFind(roots);return null;}
}
function folioFindMessage(query,occurrence,found){return 'folio-find:'+Date.now()+':'+(found?'found':'missing')+':'+occurrence+':'+encodeURIComponent(query);}
"""
}
